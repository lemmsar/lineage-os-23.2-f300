/*
 * Adapted from arm64 version.
 *
 * Copyright (C) 2012 ARM Limited
 * Copyright (C) 2015 Mentor Graphics Corporation.
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 2 as
 * published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

#include <linux/clocksource.h>
#include <linux/elf.h>
#include <linux/init.h>
#include <linux/mm.h>
#include <linux/slab.h>
#include <asm/arch_timer.h>
#include <asm/cacheflush.h>
#include <asm/vdso.h>
#include <asm/vdso_datapage.h>

static union vdso_data_store vdso_store __page_aligned_data;
static struct page *vvar_pages[2];
static struct page **text_pages;
unsigned int vdso_total_pages __read_mostly;

static int __init vdso_init(void)
{
	unsigned int i, count = (&vdso_end - &vdso_start) >> PAGE_SHIFT;

	if (!count || memcmp(&vdso_start, ELFMAG, SELFMAG))
		return -EINVAL;
	text_pages = kcalloc(count + 1, sizeof(*text_pages), GFP_KERNEL);
	if (!text_pages)
		return -ENOMEM;
	for (i = 0; i < count; i++)
		text_pages[i] = virt_to_page(&vdso_start + i * PAGE_SIZE);
	vvar_pages[0] = virt_to_page(&vdso_store);
	vdso_total_pages = 1 + count;
	return 0;
}
arch_initcall(vdso_init);

/* Called with mmap_sem write locked. The data page precedes the ELF header. */
void arm_install_vdso(struct mm_struct *mm, unsigned long addr)
{
	unsigned long len;

	mm->context.vdso = 0;
	if (!vdso_total_pages)
		return;
	if (install_special_mapping(mm, addr, PAGE_SIZE, VM_READ | VM_MAYREAD,
				    vvar_pages))
		return;
	len = (vdso_total_pages - 1) * PAGE_SIZE;
	if (install_special_mapping(mm, addr + PAGE_SIZE, len,
				    VM_READ | VM_EXEC | VM_MAYREAD | VM_MAYEXEC,
				    text_pages)) {
		do_munmap(mm, addr, PAGE_SIZE);
		return;
	}
	mm->context.vdso = addr + PAGE_SIZE;
}

/* Writers run under the timekeeper seqlock. */
void update_vsyscall(struct timespec *ts, struct timespec *wtm,
		     struct clocksource *clock, u32 mult)
{
	struct vdso_data *data = &vdso_store.data;

	data->seq_count++;
	smp_wmb();
	data->xtime_coarse_sec = ts->tv_sec;
	data->xtime_coarse_nsec = ts->tv_nsec;
	data->wtm_clock_sec = wtm->tv_sec;
	data->wtm_clock_nsec = wtm->tv_nsec;
#ifdef CONFIG_ARM_ARCH_TIMER
	data->use_arch_counter = arch_timer_vdso_clock(clock);
	if (data->use_arch_counter) {
		data->cs_cycle_last = clock->cycle_last;
		data->cs_mask = clock->mask;
		data->cs_mult = mult;
		data->cs_shift = clock->shift;
	}
#endif
	smp_wmb();
	data->seq_count++;
	flush_dcache_page(virt_to_page(data));
}

void update_vsyscall_tz(void)
{
	vdso_store.data.tz_minuteswest = sys_tz.tz_minuteswest;
	vdso_store.data.tz_dsttime = sys_tz.tz_dsttime;
	flush_dcache_page(virt_to_page(&vdso_store));
}
