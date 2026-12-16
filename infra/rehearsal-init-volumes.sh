#!/usr/bin/env bash
set -euo pipefail
umask 077
# This helper receives newly created, project-labelled volumes only.
[[ ! -e /database/PG_VERSION && ! -e /manifest/manifest-v1 ]]
mkdir -p /database /certificates /trust /db-secrets /manifest /logs /caddy-data /caddy-config
openssl req -x509 -newkey rsa:3072 -nodes -keyout /certificates/ca.key -out /certificates/ca.crt -days 30 -subj '/CN=Finance Rehearsal Database CA' 2>/dev/null
openssl req -new -newkey rsa:3072 -nodes -keyout /certificates/server.key -out /tmp/server.csr -subj '/CN=postgres' 2>/dev/null
printf 'subjectAltName=DNS:postgres,DNS:localhost,IP:127.0.0.1\nextendedKeyUsage=serverAuth\n' > /tmp/extensions
openssl x509 -req -in /tmp/server.csr -CA /certificates/ca.crt -CAkey /certificates/ca.key -CAcreateserial -out /certificates/server.crt -days 30 -extfile /tmp/extensions 2>/dev/null
cp /certificates/ca.crt /trust/ca.crt
cp /input/secrets/database/* /db-secrets/
cp /input/roles.initial.sql /db-secrets/roles.initial.sql
cp /input/secrets/runtime/* /runtime-secrets/
cp /input/secrets/migration/* /migration-secrets/
cp /input/secrets/backup/* /backup-secrets/
chmod 700 /database /db-secrets
chmod 755 /certificates /trust
chmod 600 /certificates/*.key /db-secrets/*
chmod 644 /certificates/*.crt /trust/ca.crt
chown -R 70:70 /database /certificates /db-secrets
printf 'finance-deletion-manifest-v1:NEW' > /manifest/manifest-v1
chown -R 10001:10001 /manifest /logs /caddy-data /caddy-config
chmod 700 /manifest /logs /caddy-data /caddy-config
chown -R 10001:10001 /runtime-secrets /migration-secrets /backup-secrets
chmod 700 /runtime-secrets /migration-secrets /backup-secrets
chmod 600 /runtime-secrets/* /migration-secrets/* /backup-secrets/*
