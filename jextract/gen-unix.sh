#!/bin/sh
# Run on the target OS: sh gen-unix.sh linux (or mac). Regenerates fxterm.pty4jffm.unix.<os>.libc from that OS's own headers.
set -e
OS=$1
EXTRA=""
[ "$OS" = linux ] && EXTRA="--include-struct sched_param --include-typedef __sigset_t"
[ "$OS" = mac ] && EXTRA="--include-constant POSIX_SPAWN_CLOEXEC_DEFAULT --include-constant TIOCSCTTY"
JX=${JEXTRACT:-jextract}
cd "$(dirname "$0")"
OUT=../src/main/java/fxterm/pty4jffm/unix/$OS/libc
rm -rf $OUT
$JX \
 --output ../src/main/java -t fxterm.pty4jffm.unix.$OS.libc --header-class-name Libc \
 $(sed 's/^/--include-function /' unix-functions.txt) \
 $(sed 's/^/--include-constant /' unix-constants.txt) \
 --include-struct winsize --include-typedef posix_spawnattr_t --include-typedef posix_spawn_file_actions_t --include-typedef sigset_t $EXTRA \
 unix.h
