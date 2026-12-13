// SPDX-License-Identifier: GPL-2.0
#include <linux/highmem.h>
#include <linux/kernel.h>
#include <linux/mm.h>
#include <linux/module.h>
#include <linux/ratelimit.h>
#include <linux/sched.h>
#include <linux/slab.h>
#include <linux/uaccess.h>
#include <linux/vmalloc.h>
#include <asm/checksum.h>
#include <asm/fixmap.h>
#include <asm/sections.h>

/* This tree's _etext also includes read-only data and unwind tables. */
extern char __arm_text_end[];
extern unsigned long arm_raw_copy_from_user(void *, const void __user *, unsigned long);
extern unsigned long arm_raw_copy_to_user(void __user *, const void *, unsigned long);
extern __wsum arm_raw_csum_partial_copy_from_user(const void __user *, void *, int,
						  __wsum, int *);

static bool valid_kernel_buffer(const void *ptr, unsigned long n, bool atomic_copy)
{
	/* With strict permissions the first section is reusable RAM. */
	const char *text_start = IS_ENABLED(CONFIG_STRICT_MEMORY_RWX) ?
				 _stext : _text;
	unsigned long addr = (unsigned long)ptr;
	unsigned long last = addr + n - 1;
	unsigned long stack = (unsigned long)current_thread_info();
	struct page *page;

	if (!n)
		return true;
	if (ZERO_OR_NULL_PTR(ptr) || last < addr)
		return false;
	if (addr < (unsigned long)__arm_text_end && last >= (unsigned long)text_start)
		return false;
	if (addr < stack + THREAD_SIZE && last >= stack)
		return addr >= stack && last < stack + THREAD_SIZE;
#ifdef CONFIG_HIGHMEM
	if ((addr >= PKMAP_BASE && addr < PKMAP_ADDR(LAST_PKMAP)) ||
	    (addr >= FIXADDR_START && addr < FIXADDR_TOP))
		return n <= PAGE_SIZE - offset_in_page(addr);
#endif
	/* F300 may use holes in the lowmem mapping for vmalloc. */
	if (is_vmalloc_addr(ptr)) {
		if (atomic_copy || in_atomic() || irqs_disabled())
			return true;
		return vmalloc_usercopy_ok(addr, n);
	}
	if (!virt_addr_valid(ptr) || !pfn_valid(__pa(ptr) >> PAGE_SHIFT))
		return true;
	page = virt_to_head_page(ptr);
	if (PageSlab(page))
		return slub_usercopy_ok(page, ptr, n);
	if (PageCompound(page)) {
		unsigned long offset = addr - (unsigned long)page_address(page);
		unsigned long size = PAGE_SIZE << compound_order(page);

		return offset < size && n <= size - offset;
	}
	/* Adjacent non-compound pages can belong to one allocation. */
	return true;
}

static noinline unsigned long reject(const char *what, unsigned long n,
				     unsigned long caller)
{
	pr_warn_ratelimited("ARM usercopy: rejected %s of %lu bytes at %pS (%s)\n",
			    what, n, (void *)caller, current->comm);
	return n;
}

bool arm_usercopy_ok(const void *ptr, unsigned long n, bool atomic_copy)
{
	if (likely(valid_kernel_buffer(ptr, n, atomic_copy)))
		return true;
	reject("clearing", n, _RET_IP_);
	return false;
}
EXPORT_SYMBOL(arm_usercopy_ok);

unsigned long __copy_from_user(void *to, const void __user *from, unsigned long n)
{
	if (likely(valid_kernel_buffer(to, n, false)))
		return arm_raw_copy_from_user(to, from, n);
	return reject("copy from user", n, _RET_IP_);
}

unsigned long __copy_to_user(void __user *to, const void *from, unsigned long n)
{
	if (likely(valid_kernel_buffer(from, n, false)))
		return arm_raw_copy_to_user(to, from, n);
	return reject("copy to user", n, _RET_IP_);
}

unsigned long arm_copy_from_user_inatomic(void *to, const void __user *from,
					 unsigned long n)
{
	if (likely(valid_kernel_buffer(to, n, true)))
		return arm_raw_copy_from_user(to, from, n);
	return reject("copy from user", n, _RET_IP_);
}
EXPORT_SYMBOL(arm_copy_from_user_inatomic);

unsigned long arm_copy_to_user_inatomic(void __user *to, const void *from,
				       unsigned long n)
{
	if (likely(valid_kernel_buffer(from, n, true)))
		return arm_raw_copy_to_user(to, from, n);
	return reject("copy to user", n, _RET_IP_);
}
EXPORT_SYMBOL(arm_copy_to_user_inatomic);

/* Network sends without checksum offload copy with this one. */
__wsum csum_partial_copy_from_user(const void __user *src, void *dst, int len,
				   __wsum sum, int *err_ptr)
{
	if (likely(valid_kernel_buffer(dst, len, false)))
		return arm_raw_csum_partial_copy_from_user(src, dst, len, sum,
							   err_ptr);
	reject("copy from user", len, _RET_IP_);
	*err_ptr = -EFAULT;
	return 0;
}
