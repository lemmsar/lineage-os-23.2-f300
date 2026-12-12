// SPDX-License-Identifier: GPL-2.0
/* Built against the standard userspace sync_file ABI. Needs a sw_sync guest. */
#define _GNU_SOURCE
#include <assert.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/sync_file.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

struct sw_fence {
	uint32_t value;
	char name[32];
	int32_t fd;
};

struct old_merge {
	int32_t fd2;
	char name[32];
	int32_t fd;
};

struct old_info {
	uint32_t len;
	char name[32];
	int32_t status;
};

struct old_point {
	uint32_t len;
	char obj_name[32], driver_name[32];
	int32_t status;
	uint64_t timestamp;
};

#define SW_CREATE _IOWR('W', 0, struct sw_fence)
#define SW_INC _IOW('W', 1, uint32_t)
#define OLD_MERGE _IOWR('>', 1, struct old_merge)
#define OLD_INFO _IOWR('>', 2, struct old_info)

static int create_point(int timeline)
{
	struct sw_fence arg = { .value = 1, .name = "frame" };

	assert(!ioctl(timeline, SW_CREATE, &arg));
	return arg.fd;
}

static void check_points(int fd, unsigned int count, int expected)
{
	struct sync_file_info info = {};
	struct sync_fence_info pts[2];
	char buf[512] __attribute__((aligned(8))) = {};
	struct old_info *old = (void *)buf;
	unsigned int i;
	size_t off = sizeof(*old);

	assert(count <= 2);
	assert(!ioctl(fd, SYNC_IOC_FILE_INFO, &info));
	assert(info.num_fences == count && info.status == expected);
	info.sync_fence_info = (uintptr_t)pts;
	assert(!ioctl(fd, SYNC_IOC_FILE_INFO, &info));
	old->len = sizeof(buf);
	assert(!ioctl(fd, OLD_INFO, old));
	assert(!strcmp(old->name, info.name) && old->status == info.status);
	for (i = 0; i < count; i++) {
		struct old_point point;
		assert(off + sizeof(point) <= old->len);
		/* The variable-size legacy records need not be 64-bit aligned. */
		memcpy(&point, buf + off, sizeof(point));
		assert(point.len >= sizeof(point));
		assert(!strcmp(pts[i].obj_name, point.obj_name));
		assert(!strcmp(pts[i].driver_name, point.driver_name));
		assert(pts[i].status == point.status && pts[i].flags == 0);
		assert(pts[i].timestamp_ns == point.timestamp);
		assert(!!pts[i].status == !!pts[i].timestamp_ns);
		off += point.len;
	}
	assert(off == old->len);
}

static uint64_t timestamp(int fd)
{
	struct sync_fence_info pt;
	struct sync_file_info info = { .num_fences = 1, .sync_fence_info = (uintptr_t)&pt };

	assert(!ioctl(fd, SYNC_IOC_FILE_INFO, &info) && info.status == 1);
	return pt.timestamp_ns;
}

int main(void)
{
	int a = open("/dev/sw_sync", O_RDWR), b = open("/dev/sw_sync", O_RDWR);
	struct sync_merge_data merge = { .name = "merged" };
	struct old_merge legacy = { .name = "legacy" };
	struct sync_file_info short_info = { .num_fences = 1 };
	struct sync_fence_info pt;
	uint32_t inc = 1;
	int fa, fb, done;
	uint64_t ts;

	if (a < 0 || b < 0) {
		puts("SKIP /dev/sw_sync unavailable");
		return 4;
	}
	fa = create_point(a);
	fb = create_point(b);
	merge.fd2 = fb;
	assert(!ioctl(fa, SYNC_IOC_MERGE, &merge));
	assert((fcntl(merge.fence, F_GETFD) & FD_CLOEXEC) != 0);
	legacy.fd2 = fb;
	assert(!ioctl(fa, OLD_MERGE, &legacy));
	assert(!(fcntl(legacy.fd, F_GETFD) & FD_CLOEXEC));
	check_points(fa, 1, 0);
	check_points(merge.fence, 2, 0);
	short_info.sync_fence_info = (uintptr_t)&pt;
	assert(ioctl(merge.fence, SYNC_IOC_FILE_INFO, &short_info) == -1);
	assert(errno == EINVAL);
	assert(!ioctl(a, SW_INC, &inc));
	check_points(merge.fence, 2, 0);
	assert(!ioctl(b, SW_INC, &inc));
	check_points(merge.fence, 2, 1);
	check_points(legacy.fd, 2, 1);
	ts = timestamp(fa);
	close(legacy.fd);
	close(merge.fence);
	merge.fd2 = fa;
	assert(!ioctl(fa, SYNC_IOC_MERGE, &merge));
	assert(timestamp(merge.fence) == ts);
	close(merge.fence);
	close(fa);
	close(fb);
	close(a);
	close(b);

	a = open("/dev/sw_sync", O_RDWR);
	assert(a >= 0);
	done = create_point(a);
	close(a);
	check_points(done, 1, -ENOENT);
	close(done);
	puts("PASS legacy/modern fence merge, CLOEXEC, counts, statuses and timestamps");
	return 0;
}
