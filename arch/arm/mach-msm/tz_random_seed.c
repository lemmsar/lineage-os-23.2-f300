/*
 * Seed the random pools from the TrustZone PRNG early in boot.
 *
 * Nothing mixes randomness into the pools before setup_arch() returns, so
 * without this, get_random_bytes() gives the same values on every boot when
 * start_kernel() picks the stack canary and kmem_cache_init() creates the
 * first slab caches.
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 2 and
 * only version 2 as published by the Free Software Foundation.
 */

#include <linux/kernel.h>
#include <linux/init.h>
#include <linux/random.h>
#include <linux/string.h>
#include <linux/errno.h>

#include <mach/scm.h>

#include <asm/cacheflush.h>
#include <asm/memory.h>

#include "board-dt.h"

#define TZ_SVC_CRYPTO	10
#define PRNG_CMD_ID	0x01
#define SEED_BYTES	64

struct tz_prng_data {
	u32 out_buf;
	u32 out_buf_sz;
} __packed;

/* As DEFINE_SCM_BUFFER(), but only kept for boot. */
static char tz_seed_scm_buf[PAGE_SIZE] __aligned(PAGE_SIZE) __initdata;

/*
 * Whole cache lines (L1 lines are 64 bytes; 128 is a safe bound for L2), so
 * that no other data shares a line with what the secure world writes.
 */
#define SEED_BUF_SIZE	128
static u8 tz_seed_buf[SEED_BUF_SIZE] __aligned(SEED_BUF_SIZE) __initdata;

/*
 * Called from the machine's init_early hook, at the end of setup_arch():
 * one CPU, interrupts off, before sched_init(). The scm_lock mutex is free
 * then, so scm_call_noalloc() does not sleep.
 */
void __init msm_tz_random_seed(void)
{
	struct tz_prng_data data;
	unsigned long pa = virt_to_phys(tz_seed_buf);
	u32 resp = 0;
	int ret;

	/* No dirty line may be written back over the secure world's output. */
	dmac_flush_range(tz_seed_buf, tz_seed_buf + SEED_BUF_SIZE);
	outer_flush_range(pa, pa + SEED_BUF_SIZE);

	data.out_buf = pa;
	data.out_buf_sz = SEED_BYTES;
	ret = scm_call_noalloc(TZ_SVC_CRYPTO, PRNG_CMD_ID, &data, sizeof(data),
			       &resp, sizeof(resp), tz_seed_scm_buf,
			       SCM_BUFFER_SIZE(tz_seed_scm_buf));

	outer_inv_range(pa, pa + SEED_BUF_SIZE);
	dmac_inv_range(tz_seed_buf, tz_seed_buf + SEED_BUF_SIZE);

	/* Without CONFIG_MSM_SCM the stub returns 0 and writes nothing. */
	if (!ret && !memchr_inv(tz_seed_buf, 0, SEED_BYTES))
		ret = -ENODATA;
	if (ret) {
		pr_warn("random: TrustZone PRNG failed (%d), pools not seeded\n",
			ret);
		return;
	}
	add_device_randomness(tz_seed_buf, SEED_BYTES);
	memset(tz_seed_buf, 0, SEED_BYTES);
	pr_info("random: pools seeded from the TrustZone PRNG\n");
}
