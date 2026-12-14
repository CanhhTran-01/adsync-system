#!/bin/sh
set -eu

umask 077
data_dir=/mosquitto/data
config_file=$data_dir/dynamic-security.json
plugin=/usr/lib/mosquitto_dynamic_security.so
chown mosquitto:mosquitto "$data_dir"

if [ ! -f "$config_file" ]; then
    # Khởi tạo trên listener nội bộ trước khi mở các cổng MQTT của broker.
    work_dir=$(mktemp -d)
    config_tmp=
    broker_pid=

    stop_bootstrap() {
        if [ -n "$broker_pid" ]; then
            kill "$broker_pid" 2>/dev/null || true
            wait "$broker_pid" || true
            broker_pid=
        fi
    }

    cleanup() {
        stop_bootstrap
        rm -f "$work_dir/dynamic-security.json" "$work_dir/dynamic-security.json.new" \
            "$work_dir/bootstrap.conf" "$work_dir/control.options" "$work_dir/bootstrap.log"
        rmdir "$work_dir"
        if [ -n "$config_tmp" ]; then
            rm -f "$config_tmp"
        fi
    }

    control() {
        output=$(timeout 3 mosquitto_ctrl -o "$work_dir/control.options" dynsec "$@" 2>&1) || {
            printf 'Dynamic Security command %s failed.\n' "$1" >&2
            printf '%s\n' "$output" >&2
            return 1
        }
        if printf '%s\n' "$output" | grep -q '^Error:'; then
            printf '%s\n' "$output" >&2
            return 1
        fi
    }

    set_control_identity() {
        printf '%s\n' '-h 127.0.0.1' '-p 1884' "-u $1" "-P $2" > "$work_dir/control.options"
    }

    create_client() {
        printf '%s\n%s\n' "$2" "$2" | control createClient "$1"
        control addClientRole "$1" "$1" 0
    }

    trap cleanup EXIT
    trap 'exit 1' INT TERM
    bootstrap_password=$(od -An -v -N 32 -tx1 /dev/urandom | tr -d ' \n')
    printf '%s\n%s\n' "$bootstrap_password" "$bootstrap_password" |
        mosquitto_ctrl dynsec init "$work_dir/dynamic-security.json" adsync-bootstrap
    cat > "$work_dir/bootstrap.conf" <<EOF
listener 1884 127.0.0.1
allow_anonymous false
plugin $plugin
plugin_opt_config_file $work_dir/dynamic-security.json
EOF
    set_control_identity adsync-bootstrap "$bootstrap_password"
    chown mosquitto:mosquitto "$work_dir" "$work_dir/bootstrap.conf" "$work_dir/dynamic-security.json"
    mosquitto -c "$work_dir/bootstrap.conf" > "$work_dir/bootstrap.log" 2>&1 &
    broker_pid=$!

    for attempt in 1 2 3 4 5 6 7 8 9 10; do
        if control getDefaultACLAccess subscribe 2>/dev/null; then
            break
        fi
        if [ "$attempt" -eq 10 ]; then
            cat "$work_dir/bootstrap.log" >&2
            exit 1
        fi
        sleep 0.25
    done

    # Tách quyền quản trị Dynamic Security khỏi các topic vận hành của backend.
    control setDefaultACLAccess publishClientReceive deny
    control createRole adsync-provisioner
    control addRoleACL adsync-provisioner publishClientSend '$CONTROL/dynamic-security/v1' allow 0
    control addRoleACL adsync-provisioner subscribeLiteral '$CONTROL/dynamic-security/v1/response' allow 0
    control addRoleACL adsync-provisioner publishClientReceive '$CONTROL/dynamic-security/v1/response' allow 0
    create_client adsync-provisioner "$ADSYNC_MQTT_PROVISIONER_PASSWORD"

    control createRole adsync-backend
    control addRoleACL adsync-backend publishClientSend 'adsync/devices/+/commands' allow 0
    for topic in 'adsync/devices/+/heartbeat' 'adsync/devices/+/acknowledgements'; do
        control addRoleACL adsync-backend subscribeLiteral "$topic" allow 0
        control addRoleACL adsync-backend publishClientReceive "$topic" allow 0
    done
    create_client adsync-backend "$ADSYNC_MQTT_PASSWORD"

    set_control_identity adsync-provisioner "$ADSYNC_MQTT_PROVISIONER_PASSWORD"
    control deleteClient adsync-bootstrap
    control deleteRole admin
    stop_bootstrap

    # Chỉ lưu cấu hình sau khi hoàn tất khởi tạo cả hai tài khoản.
    config_tmp=$(mktemp "$data_dir/.dynamic-security.XXXXXX")
    cp "$work_dir/dynamic-security.json" "$config_tmp"
    chown mosquitto:mosquitto "$config_tmp"
    mv "$config_tmp" "$config_file"
    config_tmp=
    cleanup
    trap - EXIT INT TERM
fi

exec mosquitto -c /mosquitto/config/mosquitto-dynamic.conf
