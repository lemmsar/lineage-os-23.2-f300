/*
 * Copyright (C) 2011-2015 The CyanogenMod Project
 * Copyright (C) 2017 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include <ctype.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <time.h>
#include <unistd.h>

#define MISC_PATH "/dev/block/platform/msm_sdcc.1/by-name/misc"
#define MISC_WIFI_ADDR_OFFSET 0x3000
#define MISC_BT_ADDR_OFFSET 0x4000

// Validates the contents of the given file
int checkAddr(char* filepath, int key) {
	char charbuf[17];
	int i, notallzeroes = 0, ret = 0;
	int checkfd = open(filepath, O_RDONLY);

	if (checkfd < 0) return 0; // doesn't exist/error

	do {
		if (key == 1) {
			if (read(checkfd, charbuf, 14) != 14) break;
			if (strncmp(charbuf, "cur_etheraddr=", 14) != 0) break;
		}

		if (read(checkfd, charbuf, 17) != 17) break;
		for (i = 0; i < 17; i++) {
			if (i % 3 != 2) {
				if (!isxdigit(charbuf[i])) break;
				if (charbuf[i] != '0') notallzeroes = 1;
			} else if (charbuf[i] != ':') break;
		}
		ret = i == 17 && notallzeroes;
	} while (0);

	close(checkfd);
	return ret;
}

// Returns 0 once all 6 address bytes at offset are read, -1 otherwise
int readMiscAddr(off_t offset, uint8_t* macbytes) {
	int ret = -1;
	int miscfd = open(MISC_PATH, O_RDONLY);

	if (miscfd < 0) return -1;

	if (lseek(miscfd, offset, SEEK_SET) == offset && read(miscfd, macbytes, 6) == 6) ret = 0;

	close(miscfd);
	return ret;
}

// Creates filepath anew. hwaddrs owns the new file, so it can write it and set its mode without
// CAP_DAC_OVERRIDE or CAP_FOWNER; init hands bdaddr to the bluetooth user afterwards.
int createAddrFile(char* filepath) {
	unlink(filepath);
	return open(filepath, O_WRONLY|O_CREAT|O_EXCL, S_IRUSR|S_IWUSR|S_IRGRP|S_IROTH);
}

// Writes a file using an address from the misc partition
// Generates a random address if the one read contains only zeroes or cannot be read
void writeAddr(char* filepath, off_t offset, int key) {
	uint8_t macbytes[6];
	char macbuf[19];
	int i, macnums = 0;
	int writefd;

	if (readMiscAddr(offset, macbytes) == 0) {
		for (i = 0; i < 6; i++) macnums |= macbytes[i];
	}

	if (macnums == 0) {
		// Last two bits of the first octet are special
		macbytes[0] = ((uint8_t) rand() % 256) << 2;
		macbytes[1] = (uint8_t) rand() % 256;
		macbytes[2] = (uint8_t) rand() % 256;
		macbytes[3] = (uint8_t) rand() % 256;
		macbytes[4] = (uint8_t) rand() % 256;
		macbytes[5] = (uint8_t) rand() % 256;
	}

	writefd = createAddrFile(filepath);
	if (writefd < 0) return;

	if (key == 1) write(writefd, "cur_etheraddr=", 14);
	sprintf(macbuf, "%02x:%02x:%02x:%02x:%02x:%02x\n",
			macbytes[0], macbytes[1], macbytes[2], macbytes[3], macbytes[4], macbytes[5]);
	write(writefd, &macbuf, 18);
	close(writefd);
	chmod(filepath,S_IRUSR|S_IWUSR|S_IRGRP|S_IROTH);
}

// Simple file copy
void copyAddr(char* source, char* dest) {
	char buffer;
	int sourcefd = open(source, O_RDONLY);
	int destfd;

	if (sourcefd < 0) return; // doesn't exist/error

	destfd = createAddrFile(dest);
	if (destfd < 0) {
		close(sourcefd);
		return;
	}

	while (read(sourcefd, &buffer, 1) == 1) {
		if (write(destfd, &buffer, 1) != 1) break;
	}

	close(sourcefd);
	close(destfd);
	chmod(dest,S_IRUSR|S_IWUSR|S_IRGRP|S_IROTH);
}

int main() {
	char *datamiscpath, *persistpath;
	srand(time(NULL));

	datamiscpath = "/data/misc/wifi/config";
	persistpath = "/persist/.macaddr";
	if (checkAddr(datamiscpath, 1) == 0) {
		if (checkAddr(persistpath, 1) == 0) {
			writeAddr(persistpath, MISC_WIFI_ADDR_OFFSET, 1);
		}
		copyAddr(persistpath, datamiscpath);
	}

	datamiscpath = "/data/misc/bluetooth/bdaddr";
	persistpath = "/persist/.baddr";
	if (checkAddr(datamiscpath, 0) == 0) {
		if (checkAddr(persistpath, 0) == 0) {
			writeAddr(persistpath, MISC_BT_ADDR_OFFSET, 0);
		}
		copyAddr(persistpath, datamiscpath);
	}

	return 0;
}
