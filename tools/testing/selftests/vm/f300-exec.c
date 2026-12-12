// SPDX-License-Identifier: GPL-2.0
/* Exercise copy_strings_kernel() on normal execs with strict ARM permissions. */
#include <errno.h>
#include <stdio.h>
#include <string.h>
#include <sys/wait.h>
#include <unistd.h>

#define ROUNDS 512

int main(int argc, char **argv)
{
	unsigned int i, faults = 0;

	if (argc == 2 && !strcmp(argv[1], "--child"))
		return 0;

	for (i = 0; i < ROUNDS; i++) {
		int status;
		pid_t pid = fork();
		pid_t done;

		if (pid < 0) {
			perror("fork");
			return 1;
		}
		if (!pid) {
			execl("/proc/self/exe", "f300-exec", "--child",
			      (char *)NULL);
			if (errno == EFAULT)
				_exit(2);
			perror("exec");
			_exit(1);
		}
		do {
			done = waitpid(pid, &status, 0);
		} while (done < 0 && errno == EINTR);
		if (done < 0) {
			perror("waitpid");
			return 1;
		}
		if (!WIFEXITED(status)) {
			fprintf(stderr, "child failed at iteration %u\n", i);
			return 1;
		}
		if (WEXITSTATUS(status) == 2)
			faults++;
		else if (WEXITSTATUS(status))
			return 1;
	}
	printf("execve: %u attempts, %u EFAULT\n", ROUNDS, faults);
	return faults != 0;
}
