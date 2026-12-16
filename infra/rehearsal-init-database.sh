#!/usr/bin/env bash
set -euo pipefail
export PGDATA=/var/lib/postgresql/data PGHOST=/tmp PGUSER=postgres
export PGPASSWORD="$(cat /run/bootstrap/admin.password)"
[[ ! -e "$PGDATA/PG_VERSION" ]]
initdb --username=postgres --auth=scram-sha-256 --pwfile=/run/bootstrap/admin.password --encoding=UTF8 --locale=C.UTF-8 >/dev/null
pg_ctl -w start -o "-c listen_addresses='' -c unix_socket_directories=/tmp" >/dev/null
trap 'pg_ctl -w -m fast stop >/dev/null' EXIT
createdb finance
psql -X -v ON_ERROR_STOP=1 -d finance -f /run/bootstrap/roles.initial.sql >/dev/null
