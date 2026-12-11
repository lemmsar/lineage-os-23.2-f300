/*
 * File cache refault detection, adapted from Linux 3.15 (a528910e12ec).
 * The refault distance is the number of evictions and activations on the
 * eviction zone's file LRU since the file offset was last reclaimed.
 *
 * This tree has page-only radix-tree walkers in vendor drivers. Keep shadows
 * outside the page cache. A hash collision discards history, never file data.
 * The mapping generation also prevents a recycled inode from matching.
 */
#include <linux/fs.h>
#include <linux/hash.h>
#include <linux/init.h>
#include <linux/log2.h>
#include <linux/mm.h>
#include <linux/shrinker.h>
#include <linux/slab.h>
#include <linux/swap.h>
#include <linux/vmstat.h>

struct shadow {
	u64 generation;
	pgoff_t index;
	unsigned long age;
	struct zone *zone;
};

struct shadow_bucket {
	spinlock_t lock;
	struct shadow *slots;
};

static struct shadow_bucket *buckets;
static unsigned int bucket_count;
static atomic_t allocated = ATOMIC_INIT(0);
static atomic_t scan_cursor = ATOMIC_INIT(0);
static atomic64_t generation = ATOMIC64_INIT(0);

static struct shadow_bucket *shadow_bucket(u64 id, pgoff_t index,
					    unsigned int *slot)
{
	u32 hash = hash_32((u32)id ^ (u32)(id >> 32), 32) + index;
	unsigned int slots = rounddown_pow_of_two(PAGE_SIZE / sizeof(struct shadow));

	hash = hash_long(hash, 32);
	*slot = hash & (slots - 1);
	return &buckets[(hash / slots) & (bucket_count - 1)];
}

/* Called with the page locked and mapping->tree_lock held. */
void workingset_eviction(struct address_space *mapping, struct page *page)
{
	struct shadow_bucket *bucket;
	struct shadow *entry;
	unsigned int slot;
	struct zone *zone = page_zone(page);
	unsigned long age = atomic_long_inc_return(&zone->inactive_age);

	if (!smp_load_acquire(&buckets) || !mapping->host || mapping != &mapping->host->i_data ||
	    !S_ISREG(mapping->host->i_mode) || PageSwapBacked(page))
		return;
	if (!mapping->workingset_id)
		mapping->workingset_id = atomic64_inc_return(&generation);
	bucket = shadow_bucket(mapping->workingset_id, page->index, &slot);
	spin_lock(&bucket->lock);
	if (!bucket->slots) {
		bucket->slots = (void *)get_zeroed_page(GFP_NOWAIT | __GFP_NOWARN |
							 __GFP_NOMEMALLOC);
		if (!bucket->slots)
			goto out;
		atomic_inc(&allocated);
	}
	entry = &bucket->slots[slot];
	entry->generation = mapping->workingset_id;
	entry->index = page->index;
	entry->age = age;
	entry->zone = zone;
out:
	spin_unlock(&bucket->lock);
}

bool workingset_refault(struct address_space *mapping, struct page *page,
			gfp_t gfp_mask)
{
	struct shadow_bucket *bucket;
	struct shadow *entry;
	unsigned int slot;
	unsigned long distance;
	bool activate = false;
	u64 id;

	if (!smp_load_acquire(&buckets))
		return false;
	spin_lock_irq(&mapping->tree_lock);
	id = mapping->workingset_id;
	if (!id)
		goto out;
	bucket = shadow_bucket(id, page->index, &slot);
	spin_lock(&bucket->lock);
	if (bucket->slots) {
		entry = &bucket->slots[slot];
		if (entry->generation == id && entry->index == page->index) {
			struct zone *zone = entry->zone;

			entry->generation = 0;
			if (!(gfp_mask & __GFP_WRITE)) {
				__inc_zone_state(zone, WORKINGSET_REFAULT);
				distance = atomic_long_read(&zone->inactive_age) - entry->age;
				activate = distance <= zone_page_state(zone, NR_ACTIVE_FILE);
				if (activate) {
					__inc_zone_page_state(page, WORKINGSET_ACTIVATE);
					atomic_long_inc(&page_zone(page)->inactive_age);
				}
			}
		}
	}
	spin_unlock(&bucket->lock);
out:
	spin_unlock_irq(&mapping->tree_lock);
	return activate;
}

/* A truncate or filesystem invalidation can change the meaning of an offset. */
void workingset_invalidate(struct address_space *mapping)
{
	spin_lock_irq(&mapping->tree_lock);
	mapping->workingset_id = 0;
	spin_unlock_irq(&mapping->tree_lock);
}

static int shrink_shadows(struct shrinker *shrinker, struct shrink_control *sc)
{
	unsigned long scanned = 0, freed = 0;

	while (freed < sc->nr_to_scan && scanned++ < bucket_count) {
		unsigned int index = (unsigned int)atomic_inc_return(&scan_cursor);
		struct shadow_bucket *bucket = &buckets[index & (bucket_count - 1)];
		struct shadow *slots;
		unsigned long flags;

		spin_lock_irqsave(&bucket->lock, flags);
		slots = bucket->slots;
		bucket->slots = NULL;
		if (slots)
			atomic_dec(&allocated);
		spin_unlock_irqrestore(&bucket->lock, flags);
		if (slots) {
			free_page((unsigned long)slots);
			freed++;
		}
	}
	return atomic_read(&allocated);
}

static struct shrinker shadow_shrinker = {
	.shrink = shrink_shadows,
	.seeks = DEFAULT_SEEKS,
};

static int __init workingset_init(void)
{
	struct shadow_bucket *table;
	unsigned int i;

	/* At most one page of history per 512 RAM pages, rounded down. */
	bucket_count = rounddown_pow_of_two(clamp(totalram_pages / 512, 1UL, 16384UL));
	table = kcalloc(bucket_count, sizeof(*table), GFP_KERNEL);
	if (!table)
		return -ENOMEM;
	for (i = 0; i < bucket_count; i++)
		spin_lock_init(&table[i].lock);
	smp_store_release(&buckets, table);
	register_shrinker(&shadow_shrinker);
	return 0;
}
subsys_initcall(workingset_init);
