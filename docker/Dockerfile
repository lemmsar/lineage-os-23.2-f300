# LineageOS 23.2 build environment for the LG Vu 3 (f300). ./f300 build creates it with the
# host user's uid/gid, so files in the source, ccache and dist directories stay owned by that user.
FROM ubuntu:20.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    bc bison build-essential ccache curl flex g++-multilib gcc-multilib git git-lfs gnupg gperf \
    imagemagick lib32ncurses5-dev lib32readline-dev lib32z1-dev libelf-dev liblz4-tool libncurses5 \
    libncurses5-dev libsdl1.2-dev libssl-dev libxml2 libxml2-utils lzop pngcrush rsync schedtool \
    squashfs-tools xsltproc zip unzip zlib1g-dev python2 python3 python-is-python3 brotli \
    fontconfig locales ca-certificates openssh-client procps file cpio kmod \
 && rm -rf /var/lib/apt/lists/* \
 && curl -fsSL -o /usr/local/bin/repo https://storage.googleapis.com/git-repo-downloads/repo \
 && chmod a+x /usr/local/bin/repo \
 && locale-gen en_US.UTF-8
ARG UID=1000
ARG GID=1000
RUN groupadd -o -g $GID builder && useradd -m -o -u $UID -g $GID -s /bin/bash builder
USER builder
ENV LANG=en_US.UTF-8 LC_ALL=en_US.UTF-8 USE_CCACHE=1 CCACHE_EXEC=/usr/bin/ccache CCACHE_DIR=/ccache
RUN git config --global user.name "f300 builder" \
 && git config --global user.email "builder@localhost" \
 && git config --global color.ui false \
 && git lfs install --skip-repo
WORKDIR /src
