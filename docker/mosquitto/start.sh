#!/bin/sh
set -eu

umask 077
touch /mosquitto/data/passwords
chown mosquitto:mosquitto /mosquitto/data/passwords
chmod 0600 /mosquitto/data/passwords

exec mosquitto -c /mosquitto/config/mosquitto.conf
