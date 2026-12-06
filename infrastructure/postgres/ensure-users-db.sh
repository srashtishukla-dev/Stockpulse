#!/bin/sh
set -eu

database_exists=$(psql -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname = 'usersdb'")
if [ "$database_exists" != "1" ]; then
    createdb usersdb
fi
