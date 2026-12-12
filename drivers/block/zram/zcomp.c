/*
 * Copyright (C) 2014 Sergey Senozhatsky.
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version
 * 2 of the License, or (at your option) any later version.
 */

#include <linux/kernel.h>
#include <linux/moduleparam.h>
#include <linux/percpu.h>
#include <linux/cpu.h>
#include <linux/string.h>
#include <linux/err.h>
#include <linux/slab.h>
#include <linux/wait.h>
#include <linux/sched.h>

#include "zcomp.h"
#include "zcomp_lzo.h"
#ifdef CONFIG_ZRAM_LZ4_COMPRESS
#include "zcomp_lz4.h"
#endif

/*
 * single zcomp_strm backend
 */
struct zcomp_strm_single {
	struct mutex strm_lock;
	struct zcomp_strm *zstrm;
};

/*
 * multi zcomp_strm backend
 */
struct zcomp_strm_multi {
	/* Idle streams may migrate or be stolen, including from offline CPUs. */
	struct zcomp_strm * __percpu *local;
	/* protect strm list */
	spinlock_t strm_lock;
	/* max possible number of zstrm streams */
	int max_strm;
	/* Live streams and allocation reservations, protected by strm_lock. */
	int avail_strm;
	int allocating;
	/* list of available strms */
	struct list_head idle_strm;
	wait_queue_head_t strm_wait;
};

static bool cpu_local_streams = true;
module_param(cpu_local_streams, bool, 0444);
MODULE_PARM_DESC(cpu_local_streams, "Cache idle multi-stream workspaces per CPU");

static struct zcomp_backend *backends[] = {
	&zcomp_lzo,
#ifdef CONFIG_ZRAM_LZ4_COMPRESS
	&zcomp_lz4,
#endif
	NULL
};

static struct zcomp_backend *find_backend(const char *compress)
{
	int i = 0;
	while (backends[i]) {
		if (sysfs_streq(compress, backends[i]->name))
			break;
		i++;
	}
	return backends[i];
}

static void zcomp_strm_free(struct zcomp *comp, struct zcomp_strm *zstrm)
{
	if (zstrm->private)
		comp->backend->destroy(zstrm->private);
	free_pages((unsigned long)zstrm->buffer, 1);
	kfree(zstrm);
}

/*
 * allocate new zcomp_strm structure with ->private initialized by
 * backend, return NULL on error
 */
static struct zcomp_strm *zcomp_strm_alloc(struct zcomp *comp, gfp_t flags)
{
	struct zcomp_strm *zstrm = kmalloc(sizeof(*zstrm), flags);
	if (!zstrm)
		return NULL;

	zstrm->private = comp->backend->create(flags);
	/*
	 * allocate 2 pages. 1 for compressed data, plus 1 extra for the
	 * case when compressed size is larger than the original one
	 */
	zstrm->buffer = (void *)__get_free_pages(flags | __GFP_ZERO, 1);
	if (!zstrm->private || !zstrm->buffer) {
		zcomp_strm_free(comp, zstrm);
		zstrm = NULL;
	}
	return zstrm;
}

/* The shared list holds overflow when a CPU already has an idle stream. */
static struct zcomp_strm *take_idle_locked(struct zcomp_strm_multi *zs)
{
	struct zcomp_strm *strm;
	int cpu;

	if (!list_empty(&zs->idle_strm)) {
		strm = list_first_entry(&zs->idle_strm, struct zcomp_strm, list);
		list_del(&strm->list);
		return strm;
	}
	if (zs->local) {
		for_each_possible_cpu(cpu) {
			struct zcomp_strm **slot = per_cpu_ptr(zs->local, cpu);

			if (!ACCESS_ONCE(*slot))
				continue;
			strm = xchg(slot, NULL);
			if (strm)
				return strm;
		}
	}
	return NULL;
}

static struct zcomp_strm *take_idle(struct zcomp_strm_multi *zs)
{
	struct zcomp_strm *strm;

	if (zs->local) {
		int cpu = get_cpu();
		strm = xchg(per_cpu_ptr(zs->local, cpu), NULL);
		put_cpu();
		if (strm)
			return strm;
	}

	spin_lock(&zs->strm_lock);
	strm = take_idle_locked(zs);
	spin_unlock(&zs->strm_lock);
	return strm;
}

static struct zcomp_strm *zcomp_strm_multi_find(struct zcomp *comp)
{
	struct zcomp_strm_multi *zs = comp->stream;
	struct zcomp_strm *strm = take_idle(zs);

	if (!strm) {
		spin_lock(&zs->strm_lock);
		if (zs->allocating < zs->max_strm - zs->avail_strm) {
			zs->allocating++;
			spin_unlock(&zs->strm_lock);
			strm = zcomp_strm_alloc(comp, GFP_NOIO | __GFP_NORETRY |
						__GFP_NOWARN);
			spin_lock(&zs->strm_lock);
			zs->allocating--;
			if (strm)
				zs->avail_strm++;
		}
		spin_unlock(&zs->strm_lock);
	}

	for (;;) {
		if (!strm)
			wait_event(zs->strm_wait,
				   (strm = take_idle(zs)) != NULL);

		/*
		 * A limit change can overlap allocation, and an awakened
		 * waiter can take an idle stream before trim_idle() sees it.
		 * Retire surplus streams before passing them to the caller.
		 */
		if (likely(ACCESS_ONCE(zs->avail_strm) <=
			   ACCESS_ONCE(zs->max_strm)))
			return strm;
		spin_lock(&zs->strm_lock);
		if (zs->avail_strm <= zs->max_strm) {
			spin_unlock(&zs->strm_lock);
			return strm;
		}
		zs->avail_strm--;
		spin_unlock(&zs->strm_lock);
		zcomp_strm_free(comp, strm);
		strm = NULL;
	}
}

/* Detach under the lock; backend destruction may call vfree(). */
static void trim_idle(struct zcomp *comp)
{
	struct zcomp_strm_multi *zs = comp->stream;
	struct zcomp_strm *strm;

	spin_lock(&zs->strm_lock);
	while (zs->avail_strm > zs->max_strm) {
		strm = take_idle_locked(zs);
		if (!strm)
			break;
		zs->avail_strm--;
		spin_unlock(&zs->strm_lock);
		zcomp_strm_free(comp, strm);
		spin_lock(&zs->strm_lock);
	}
	spin_unlock(&zs->strm_lock);
}

static void zcomp_strm_multi_release(struct zcomp *comp, struct zcomp_strm *strm)
{
	struct zcomp_strm_multi *zs = comp->stream;
	bool cached = false;

	if (zs->local) {
		int cpu = get_cpu();
		cached = !cmpxchg(per_cpu_ptr(zs->local, cpu), NULL, strm);
		put_cpu();
	}
	if (!cached) {
		spin_lock(&zs->strm_lock);
		list_add(&strm->list, &zs->idle_strm);
		spin_unlock(&zs->strm_lock);
	}

	/* Publish the stream before checking for waiters or a concurrent shrink. */
	smp_mb();
	if (waitqueue_active(&zs->strm_wait))
		wake_up(&zs->strm_wait);
	if (unlikely(ACCESS_ONCE(zs->avail_strm) > ACCESS_ONCE(zs->max_strm)))
		trim_idle(comp);
}

static bool zcomp_strm_multi_set_max_streams(struct zcomp *comp, int num_strm)
{
	struct zcomp_strm_multi *zs = comp->stream;

	spin_lock(&zs->strm_lock);
	zs->max_strm = num_strm;
	spin_unlock(&zs->strm_lock);
	trim_idle(comp);
	return true;
}

static void zcomp_strm_multi_destroy(struct zcomp *comp)
{
	struct zcomp_strm_multi *zs = comp->stream;

	/* zram reset has drained all I/O, including outstanding stream leases. */
	zcomp_strm_multi_set_max_streams(comp, 0);
	free_percpu(zs->local);
	kfree(zs);
}

static int zcomp_strm_multi_create(struct zcomp *comp, int max_strm)
{
	struct zcomp_strm *zstrm;
	struct zcomp_strm_multi *zs;

	comp->destroy = zcomp_strm_multi_destroy;
	comp->strm_find = zcomp_strm_multi_find;
	comp->strm_release = zcomp_strm_multi_release;
	comp->set_max_streams = zcomp_strm_multi_set_max_streams;
	zs = kmalloc(sizeof(struct zcomp_strm_multi), GFP_KERNEL);
	if (!zs)
		return -ENOMEM;

	comp->stream = zs;
	spin_lock_init(&zs->strm_lock);
	INIT_LIST_HEAD(&zs->idle_strm);
	init_waitqueue_head(&zs->strm_wait);
	zs->max_strm = max_strm;
	zs->avail_strm = 1;
	zs->allocating = 0;

	zstrm = zcomp_strm_alloc(comp, GFP_KERNEL);
	if (!zstrm) {
		kfree(zs);
		return -ENOMEM;
	}
	zs->local = cpu_local_streams ? alloc_percpu(struct zcomp_strm *) : NULL;
	list_add(&zstrm->list, &zs->idle_strm);
	return 0;
}

static struct zcomp_strm *zcomp_strm_single_find(struct zcomp *comp)
{
	struct zcomp_strm_single *zs = comp->stream;
	mutex_lock(&zs->strm_lock);
	return zs->zstrm;
}

static void zcomp_strm_single_release(struct zcomp *comp,
		struct zcomp_strm *zstrm)
{
	struct zcomp_strm_single *zs = comp->stream;
	mutex_unlock(&zs->strm_lock);
}

static bool zcomp_strm_single_set_max_streams(struct zcomp *comp, int num_strm)
{
	/* zcomp_strm_single support only max_comp_streams == 1 */
	return false;
}

static void zcomp_strm_single_destroy(struct zcomp *comp)
{
	struct zcomp_strm_single *zs = comp->stream;
	zcomp_strm_free(comp, zs->zstrm);
	kfree(zs);
}

static int zcomp_strm_single_create(struct zcomp *comp)
{
	struct zcomp_strm_single *zs;

	comp->destroy = zcomp_strm_single_destroy;
	comp->strm_find = zcomp_strm_single_find;
	comp->strm_release = zcomp_strm_single_release;
	comp->set_max_streams = zcomp_strm_single_set_max_streams;
	zs = kmalloc(sizeof(struct zcomp_strm_single), GFP_KERNEL);
	if (!zs)
		return -ENOMEM;

	comp->stream = zs;
	mutex_init(&zs->strm_lock);
	zs->zstrm = zcomp_strm_alloc(comp, GFP_KERNEL);
	if (!zs->zstrm) {
		kfree(zs);
		return -ENOMEM;
	}
	return 0;
}

/* show available compressors */
ssize_t zcomp_available_show(const char *comp, char *buf)
{
	ssize_t sz = 0;
	int i = 0;

	while (backends[i]) {
		if (sysfs_streq(comp, backends[i]->name))
			sz += scnprintf(buf + sz, PAGE_SIZE - sz - 2,
					"[%s] ", backends[i]->name);
		else
			sz += scnprintf(buf + sz, PAGE_SIZE - sz - 2,
					"%s ", backends[i]->name);
		i++;
	}
	sz += scnprintf(buf + sz, PAGE_SIZE - sz, "\n");
	return sz;
}

bool zcomp_set_max_streams(struct zcomp *comp, int num_strm)
{
	return comp->set_max_streams(comp, num_strm);
}

struct zcomp_strm *zcomp_strm_find(struct zcomp *comp)
{
	return comp->strm_find(comp);
}

void zcomp_strm_release(struct zcomp *comp, struct zcomp_strm *zstrm)
{
	comp->strm_release(comp, zstrm);
}

int zcomp_compress(struct zcomp *comp, struct zcomp_strm *zstrm,
		const unsigned char *src, size_t *dst_len)
{
	return comp->backend->compress(src, zstrm->buffer, dst_len,
			zstrm->private);
}

int zcomp_decompress(struct zcomp *comp, const unsigned char *src,
		size_t src_len, unsigned char *dst)
{
	return comp->backend->decompress(src, src_len, dst);
}

void zcomp_destroy(struct zcomp *comp)
{
	comp->destroy(comp);
	kfree(comp);
}

/*
 * search available compressors for requested algorithm.
 * allocate new zcomp and initialize it. return compressing
 * backend pointer or ERR_PTR if things went bad. ERR_PTR(-EINVAL)
 * if requested algorithm is not supported, ERR_PTR(-ENOMEM) in
 * case of allocation error, or any other error potentially
 * returned by functions zcomp_strm_{multi,single}_create.
 */
struct zcomp *zcomp_create(const char *compress, int max_strm)
{
	struct zcomp *comp;
	struct zcomp_backend *backend;
	int error;

	backend = find_backend(compress);
	if (!backend)
		return ERR_PTR(-EINVAL);

	comp = kzalloc(sizeof(struct zcomp), GFP_KERNEL);
	if (!comp)
		return ERR_PTR(-ENOMEM);

	comp->backend = backend;
	if (max_strm > 1)
		error = zcomp_strm_multi_create(comp, max_strm);
	else
		error = zcomp_strm_single_create(comp);
	if (error) {
		kfree(comp);
		return ERR_PTR(error);
	}
	return comp;
}
