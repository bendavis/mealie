#!/bin/sh
set -eu

if [ "$(id -u)" != 0 ]; then
    echo "Use docker compose exec --user root to start the native login as the Mealie ACP user." >&2
    exit 1
fi

exec env -i PATH="$PATH" TERM="${TERM:-xterm}" ACP_HOME="${ACP_HOME:-/var/lib/mealie-acp}" \
    gosu mealie-acp /usr/local/bin/python /usr/local/libexec/mealie-acp-agent.py login "$@"
