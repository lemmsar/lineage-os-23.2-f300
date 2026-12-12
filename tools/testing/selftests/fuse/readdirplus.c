// SPDX-License-Identifier: GPL-2.0
/* Run as root on a kernel with /dev/fuse. Uses a private, temporary mount. */
#define _GNU_SOURCE
#include <assert.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/fuse.h>
#include <sched.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/mount.h>
#include <sys/prctl.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/uio.h>
#include <sys/wait.h>
#include <unistd.h>

static const char *const names[] = { "one", "two", "subdir" };
#define ENTRIES (sizeof(names) / sizeof(names[0]))
struct counts {
	unsigned int plain, plus, lookups;
	unsigned int granted[ENTRIES], forgotten[ENTRIES];
};

static void entry(struct fuse_entry_out *e, unsigned int i, unsigned int ttl)
{
	e->nodeid = i + 2;
	e->generation = 1;
	e->entry_valid = e->attr_valid = ttl;
	e->attr.ino = e->nodeid;
	e->attr.mode = i == 2 ? S_IFDIR | 0755 : S_IFREG | 0644;
	e->attr.nlink = i == 2 ? 2 : 1;
}

static size_t listing(char *buf, unsigned int start, int plus, unsigned int ttl,
		      struct counts *c)
{
	size_t off = 0;
	unsigned int i;

	for (i = start; i < ENTRIES; i++) {
		struct fuse_direntplus *p = (void *)(buf + off);
		struct fuse_dirent *d = plus ? &p->dirent : (void *)(buf + off);
		if (plus) {
			entry(&p->entry_out, i, ttl);
			c->granted[i]++;
		}
		d->ino = i + 2;
		d->off = i + 1;
		d->type = i == 2 ? DT_DIR : DT_REG;
		d->namelen = strlen(names[i]);
		memcpy(d->name, names[i], d->namelen);
		off += plus ? FUSE_DIRENTPLUS_SIZE(p) : FUSE_DIRENT_SIZE(d);
	}
	return off;
}

static void forget(struct counts *c, uint64_t node, uint64_t n)
{
	/* The mount holds an implicit lookup of the root until unmount. */
	if (node == FUSE_ROOT_ID) {
		assert(n == 1);
		return;
	}
	assert(node >= 2 && node < ENTRIES + 2);
	c->forgotten[node - 2] += n;
	assert(c->forgotten[node - 2] <= c->granted[node - 2]);
}

static void serve(int fd, int minor, int advertise, unsigned int ttl, struct counts *c)
{
	char msg[8192] __attribute__((aligned(8)));
	char body[4096] __attribute__((aligned(8)));
	struct fuse_in_header *in = (void *)msg;

	for (;;) {
		struct fuse_out_header out = {0};
		struct iovec vec[] = {{&out, sizeof(out)}, {body, 0}};
		unsigned int i;
		ssize_t n = read(fd, msg, sizeof(msg));
		if (n < 0 && errno == ENODEV)
			return;
		assert(n >= (ssize_t)sizeof(*in));
		out.unique = in->unique;
		memset(body, 0, sizeof(body));
		switch (in->opcode) {
		case FUSE_INIT: {
			struct fuse_init_in *q = (void *)(in + 1);
			struct fuse_init_out *r = (void *)body;
			assert(q->minor >= 21 && (q->flags & FUSE_DO_READDIRPLUS));
			r->major = 7;
			r->minor = minor;
			r->flags = advertise ? FUSE_DO_READDIRPLUS : 0;
			r->max_write = 4096;
			vec[1].iov_len = 24; /* size for protocol 7.18 through 7.21 */
			break;
		}
		case FUSE_OPENDIR:
			vec[1].iov_len = sizeof(struct fuse_open_out);
			break;
		case FUSE_READDIR:
		case FUSE_READDIRPLUS: {
			struct fuse_read_in *q = (void *)(in + 1);
			int plus = in->opcode == FUSE_READDIRPLUS;
			assert(plus == (minor >= 21 && advertise));
			if (plus)
				c->plus++;
			else
				c->plain++;
			vec[1].iov_len = listing(body, q->offset, plus, ttl, c);
			break;
		}
		case FUSE_LOOKUP:
			for (i = 0; i < ENTRIES; i++)
				if (!strcmp((char *)(in + 1), names[i]))
					break;
			assert(i < ENTRIES);
			entry((void *)body, i, ttl);
			c->granted[i]++;
			c->lookups++;
			vec[1].iov_len = sizeof(struct fuse_entry_out);
			break;
		case FUSE_GETATTR: {
			struct fuse_attr_out *a = (void *)body;
			a->attr.ino = in->nodeid;
			a->attr.mode = in->nodeid == 1 || in->nodeid == 4 ?
				       S_IFDIR | 0755 : S_IFREG | 0644;
			a->attr.nlink = 1;
			vec[1].iov_len = sizeof(*a);
			break;
		}
		case FUSE_FORGET: {
			struct fuse_forget_in *q = (void *)(in + 1);
			forget(c, in->nodeid, q->nlookup);
			continue;
		}
		case FUSE_BATCH_FORGET: {
			struct fuse_batch_forget_in *q = (void *)(in + 1);
			struct fuse_forget_one *f = (void *)(q + 1);
			for (i = 0; i < q->count; i++)
				forget(c, f[i].nodeid, f[i].nlookup);
			continue;
		}
		case FUSE_RELEASEDIR:
		case FUSE_DESTROY:
			break;
		default:
			out.error = -ENOSYS;
		}
		out.len = sizeof(out) + vec[1].iov_len;
		assert(writev(fd, vec, 2) == out.len);
	}
}

static void invalidate(int fd, const char *name)
{
	struct fuse_out_header out = { .error = FUSE_NOTIFY_INVAL_ENTRY };
	struct fuse_notify_inval_entry_out arg = { .parent = 1, .namelen = strlen(name) };
	struct iovec v[] = {{&out, sizeof(out)}, {&arg, sizeof(arg)},
			    {(void *)name, arg.namelen + 1}};
	out.len = sizeof(out) + sizeof(arg) + arg.namelen + 1;
	assert(writev(fd, v, 3) == out.len);
}

static void run(char *mnt, int minor, int advertise, unsigned int ttl)
{
	struct counts *c = mmap(NULL, sizeof(*c), PROT_READ | PROT_WRITE,
				MAP_ANONYMOUS | MAP_SHARED, -1, 0);
	int fd = open("/dev/fuse", O_RDWR), status, dirfd;
	char opts[96], buf[32] __attribute__((aligned(8)));
	struct dirent64 *de = (void *)buf;
	unsigned int i;
	struct stat st;
	pid_t pid, parent = getpid();

	assert(fd >= 0 && c != MAP_FAILED);
	snprintf(opts, sizeof(opts), "fd=%d,rootmode=40000,user_id=0,group_id=0", fd);
	assert(!mount("test", mnt, "fuse", MS_NODEV | MS_NOSUID, opts));
	pid = fork();
	assert(pid >= 0);
	if (!pid) {
		assert(!prctl(PR_SET_PDEATHSIG, SIGKILL) && getppid() == parent);
		serve(fd, minor, advertise, ttl, c);
		_exit(0);
	}
	dirfd = open(mnt, O_RDONLY | O_DIRECTORY);
	assert(dirfd >= 0);
	for (i = 0; i < ENTRIES; i++) {
		/* Each syscall can emit only one of the three returned records. */
		assert(syscall(SYS_getdents64, dirfd, buf, sizeof(buf)) > 0);
		assert(!strcmp(de->d_name, names[i]));
		assert(!fstatat(dirfd, names[i], &st, 0));
		assert(i == 2 ? S_ISDIR(st.st_mode) : S_ISREG(st.st_mode));
	}
	assert(syscall(SYS_getdents64, dirfd, buf, sizeof(buf)) == 0);
	assert(c->lookups == (minor >= 21 && advertise && ttl ? 0U : ENTRIES));
	for (i = 0; i < ENTRIES; i++)
		invalidate(fd, names[i]);
	for (i = 0; i < 200 && memcmp(c->granted, c->forgotten, sizeof(c->granted)); i++)
		usleep(10000);
	assert(!memcmp(c->granted, c->forgotten, sizeof(c->granted)));
	close(dirfd);
	for (i = 0; umount(mnt); i++) {
		assert(errno == EBUSY && i < 200);
		usleep(10000);
	}
	close(fd);
	assert(waitpid(pid, &status, 0) == pid && WIFEXITED(status) && !WEXITSTATUS(status));
	printf("PASS 7.%d flag=%d ttl=%u READDIR=%u PLUS=%u LOOKUP=%u; references balanced\n",
	       minor, advertise, ttl, c->plain, c->plus, c->lookups);
	munmap(c, sizeof(*c));
}

int main(void)
{
	char dir[] = "./fuse-test-XXXXXX";
	assert(!unshare(CLONE_NEWNS));
	assert(!mount(NULL, "/", NULL, MS_PRIVATE | MS_REC, NULL));
	assert(mkdtemp(dir));
	run(dir, 18, 0, 60);
	run(dir, 21, 0, 60);
	run(dir, 21, 1, 60);
	run(dir, 21, 1, 0);
	assert(!rmdir(dir));
	return 0;
}
