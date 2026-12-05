#!/bin/sh
# Run on Windows with the Windows SDK installed: sh gen.sh. Regenerates fxterm.pty4jffm.win.kernel32 from the SDK headers.
# JEXTRACT is the jextract command (default: jextract on PATH).
set -e
JX=${JEXTRACT:-jextract}
cd "$(dirname "$0")"
rm -rf ../src/main/java/fxterm/pty4jffm/win/kernel32
$JX \
 --output ../src/main/java -t fxterm.pty4jffm.win.kernel32 -l kernel32 --header-class-name Kernel32 \
 $(sed 's/^/--include-function /' functions.txt) \
 $(sed 's/^/--include-constant /' constants.txt) \
 --include-struct _STARTUPINFOW --include-struct _STARTUPINFOEXW --include-struct _PROCESS_INFORMATION --include-struct _COORD --include-struct _SECURITY_ATTRIBUTES \
 --include-typedef STARTUPINFOEXW --include-typedef PROCESS_INFORMATION --include-typedef COORD \
 conpty.h
