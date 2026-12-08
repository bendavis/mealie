#!/bin/bash
# Start Backend API

# Get PUID/PGID
PUID=${PUID:-911}
PGID=${PGID:-911}
BASH_SOURCE=${BASH_SOURCE:-$0}

add_user() {
    groupmod -o -g "$PGID" abc
    usermod -o -u "$PUID" abc
}

start_acp_broker() {
    local acp_home="${ACP_HOME:-/var/lib/mealie-acp}"
    local data_dir="${DATA_DIR:-/app/data}"

    acp_home="$(realpath -m "$acp_home")"
    data_dir="$(realpath -m "$data_dir")"
    if ! install -d -o mealie-acp -g mealie-acp -m 0700 "$acp_home" ||
       ! install -d -o mealie-acp -g "$PGID" -m 2750 /run/mealie-acp ||
       ! install -d -o "$PUID" -g "$PGID" -m 0700 "$data_dir"; then
        echo "Could not prepare the private Ask AI ACP directories." >&2
        return
    fi

    env -i PATH="$PATH" ACP_HOME="$acp_home" gosu mealie-acp /bin/sh -c '
        while true; do
            /usr/local/bin/python /usr/local/libexec/mealie-acp-agent.py serve
            sleep 3
        done
    ' &
}

change_user() {
    local acp_uid
    acp_uid="$(id -u mealie-acp)"
    if [ "$(id -u)" = "$acp_uid" ]; then
        echo "The Mealie web application must use a different UID from the ACP agents." >&2
        exit 1
    fi

    if [ "$(id -u)" = $PUID ]; then
        echo "
        User uid:    $PUID
        User gid:    $PGID
        "
    elif [ "$(id -u)" = "0" ]; then
        # If container is started as root then create a new user and switch to it
        local acp_home data_dir
        acp_home="$(realpath -m "${ACP_HOME:-/var/lib/mealie-acp}")"
        data_dir="$(realpath -m "${DATA_DIR:-/app/data}")"
        if [[ "$acp_home/" = /app/* || "$acp_home/" = "$data_dir/"* ||
              "$data_dir/" = "$acp_home/"* || "$acp_home" = / || "$data_dir" = / ]]; then
            echo "ACP_HOME must be separate from /app and DATA_DIR." >&2
            exit 1
        fi
        add_user
        if [ "$(id -u abc)" = "$acp_uid" ]; then
            echo "PUID must be different from the ACP agent UID." >&2
            exit 1
        fi
        chown -R $PUID:$PGID /app
        start_acp_broker

        echo "Switching to dedicated user"
        exec gosu $PUID "$BASH_SOURCE" "$@"
    fi
}

init() {
    # $MEALIE_HOME directory
    cd /app

    # Activate our virtual environment here
    . /opt/mealie/bin/activate
}

load_secrets() {
    # Each of these environment variables will support a `_FILE` suffix that allows
    # for setting the environment variable through the Docker Compose secret
    # pattern.
    local -a secret_supported_vars=(
        "POSTGRES_USER"
        "POSTGRES_PASSWORD"
        "POSTGRES_SERVER"
        "POSTGRES_PORT"
        "POSTGRES_DB"
        "POSTGRES_URL_OVERRIDE"

        "SMTP_HOST"
        "SMTP_PORT"
        "SMTP_USER"
        "SMTP_PASSWORD"

        "LDAP_SERVER_URL"
        "LDAP_QUERY_PASSWORD"

        "OIDC_CONFIGURATION_URL"
        "OIDC_CLIENT_ID"
        "OIDC_NATIVE_CLIENT_ID"
        "OIDC_CLIENT_SECRET"
    )
    local var file_var secret_file secret_value

    # If any secrets are set, prefer them over base environment variables.
    for var in "${secret_supported_vars[@]}"; do
        file_var="${var}_FILE"
        if [ -n "${!file_var}" ]; then
            secret_file="${!file_var}"
            if [ ! -f "$secret_file" ] || [ ! -r "$secret_file" ]; then
                echo "ERROR: $file_var must point to a readable regular file." >&2
                return 1
            fi
            # Check the read separately: export would mask a failed substitution.
            if ! secret_value=$(cat -- "$secret_file" 2>/dev/null); then
                echo "ERROR: Unable to read the secret configured by $file_var." >&2
                return 1
            fi
            if [ -z "$secret_value" ]; then
                echo "WARN: The secret configured by $file_var is empty; using an empty value." >&2
            fi
            export "$var=$secret_value"
        fi
    done
}

change_user
init
# load_secrets yields on error with `return` not `exit` and set -e isn't in effect here so
#    we catch any non-zero exit codes from load_secrets and exit instead of letting startup
#    continue after missing/unreadable secrets.
load_secrets || exit 1

# Preserve HOST_IP from the environment. AppSettings supplies the default when unset.
exec mealie
