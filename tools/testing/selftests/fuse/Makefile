CC := $(CROSS_COMPILE)gcc
CFLAGS += -O2 -Wall -I../../../../usr/include

all: readdirplus

run_tests: all
	./readdirplus

clean:
	$(RM) readdirplus

.PHONY: all run_tests clean
