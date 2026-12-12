CC := $(CROSS_COMPILE)gcc
CFLAGS += -O2 -Wall

all: fence-abi

run_tests: all
	./fence-abi

clean:
	$(RM) fence-abi

.PHONY: all run_tests clean
