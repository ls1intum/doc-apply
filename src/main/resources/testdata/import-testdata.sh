#!/bin/bash
export MSYS_NO_PATHCONV=1

###############################################################################
# 🧪 DocApply Test Data Import Script
#
# This script imports all SQL files located in:
#   src/main/resources/testdata/ and its subdirectories, sorted alphabetically.
#
# ✅ Platform-independent:
#   - Works on macOS, Linux, and Windows (via Git Bash).
#
# ⚙️ Usage:
#   1. Add your test SQL files inside src/main/resources/testdata/
#      → Example: src/main/resources/testdata/usermanagement/01_users.sql
#
#   2. Run this script via terminal or Git Bash:
#      ./import-testdata.sh              asks whether to reset the database first
#      ./import-testdata.sh --reset      empties all tables, then imports
#      ./import-testdata.sh --no-reset   imports into the existing data
#
# 🔐 DB Connection:
#   - Compose service: postgres (docker/local-setup/services.yml)
#   - Username: docapply
#   - Database: docapply
#
# 🐳 Runs psql inside the local Docker PostgreSQL container, so no database
#     client needs to be installed on the host.
#
# ❗ Ensure that:
#   - The Docker services are running (docker compose -f docker/local-setup/services.yml up -d)
#   - The server has been started once so Liquibase has created the schema
###############################################################################

usage() {
  echo "Usage: $0 [--reset | --no-reset]"
  echo "  --reset     empty all tables (00_drop_all_tables.sql) before importing"
  echo "  --no-reset  import into the existing data"
  echo "Without a flag, the script asks in an interactive terminal."
}

RESET_DB=""
for arg in "$@"; do
  case "$arg" in
    --reset) RESET_DB="y" ;;
    --no-reset) RESET_DB="n" ;;
    -h | --help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $arg"
      usage
      exit 1
      ;;
  esac
done

# Configuration variables
DB_NAME="docapply"
DB_USER="docapply"

# Path to testdata SQL files
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SQL_PATH="$SCRIPT_DIR"

# Sample documents for the documents seed (08a_documents.sql).
# The rows reference the PDFs in documents/ by their file names, so we copy them into the
# storage root, where DocumentService resolves single-name paths.
DOCUMENTS_SRC="$SCRIPT_DIR/documents"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../../.." && pwd)"
COMPOSE_FILE="$PROJECT_ROOT/docker/local-setup/services.yml"
STORAGE_ROOT="${AET_STORAGE_ROOT:-$PROJECT_ROOT/storage/docs}"

echo "Importing SQL test data into PostgreSQL database '$DB_NAME'..."
echo "Searching for SQL files in: $SQL_PATH"

# Run psql inside the postgres compose service; ON_ERROR_STOP makes a failing statement fail the file
run_psql() {
  docker compose -f "$COMPOSE_FILE" exec -T postgres psql -q -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1
}

# Check that the postgres container is running
if [ -z "$(docker compose -f "$COMPOSE_FILE" ps -q postgres 2>/dev/null)" ]; then
  echo "PostgreSQL container is not running. Start it with: docker compose -f docker/local-setup/services.yml up -d"
  exit 1
fi

# Without a flag, ask in an interactive terminal; without a terminal there is nobody to answer, so stop instead of looping
if [ -z "$RESET_DB" ]; then
  if [ ! -t 0 ]; then
    echo "No terminal to ask whether to reset the database. Pass --reset or --no-reset."
    usage
    exit 1
  fi
  while true; do
    if ! read -r -p "Do you want to reset the database (run 00_drop_all_tables.sql)? (y/n): " RESET_DB; then
      echo
      echo "No answer given. Pass --reset or --no-reset."
      exit 1
    fi
    case "$RESET_DB" in
      y | Y)
        RESET_DB="y"
        break
        ;;
      n | N)
        RESET_DB="n"
        break
        ;;
      *) echo "Invalid input. Please enter y or n." ;;
    esac
  done
fi

if [ "$RESET_DB" == "y" ]; then
  DROP_FILE="$SQL_PATH/00_drop_all_tables.sql"
  if [ ! -f "$DROP_FILE" ]; then
    echo "Reset script not found at: $DROP_FILE"
    exit 1
  fi
  echo "Resetting database..."
  if ! run_psql < "$DROP_FILE"; then
    echo "ERROR while resetting the database"
    exit 1
  fi
else
  echo "Skipping database reset."
fi

# Copy the sample documents into the configured storage root, so 08a_documents.sql references readable files
if [ -d "$DOCUMENTS_SRC" ]; then
  mkdir -p "$STORAGE_ROOT"
  cp "$DOCUMENTS_SRC"/*.pdf "$STORAGE_ROOT"/
  echo "Copied sample documents to: $STORAGE_ROOT"
else
  echo "WARNING: Sample documents not found at $DOCUMENTS_SRC. Seeded documents will not be downloadable."
fi

# Find and run only SQL files under testdata folder (and subfolders)
# Find and run all SQL files except the reset script
# The combined/ subfolder holds a single concatenated dump for one-shot execution
# on deployed environments — skip it locally so we don't double-run every statement.
while IFS= read -r file; do
  echo "Attempting to run: $file"

  if [ ! -s "$file" ]; then
    echo "WARNING: File is empty - $file"
  fi

  if ! run_psql < "$file"; then
    echo "ERROR while importing $file"
    exit 1
  fi
done < <(find "$SQL_PATH" -type f -name "*.sql" ! -name "00_drop_all_tables.sql" ! -path "*/combined/*" | sort)

echo "Success: All test data imported successfully."
