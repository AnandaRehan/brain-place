#!/usr/bin/env bash
#
# Initialize a new project from this template.
#
# This script is destructive: run it on a copy of the template, not on the
# template repository itself. It renames the package, app label, theme and
# Gradle project name, then removes the old screenshot goldens.

set -euo pipefail

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
ROOT_DIR=$(dirname "$SCRIPT_DIR")
cd "$ROOT_DIR"

APP_NAME=""
NEW_PACKAGE=""
PROJECT_NAME=""
THEME_NAME=""
KEEP_SCREENSHOTS=false
ASSUME_YES=false

usage() {
  cat <<'EOF'
Usage:
  scripts/init-project.sh [options] "Nama Aplikasi" com.perusahaan.app

Options:
  -p, --project-name NAMA   Nama root project Gradle (default: nama aplikasi)
  -t, --theme-name NAMA     Nama theme tanpa prefix "Theme." (default: dari nama aplikasi)
  -k, --keep-screenshots    Jangan hapus golden screenshot lama
  -y, --yes                 Lewati konfirmasi
  -h, --help                Tampilkan bantuan

Contoh:
  ./scripts/init-project.sh "Nama App" com.perusahaan.namaapp
  ./scripts/init-project.sh -p NamaApp -t NamaApp "Nama App" com.perusahaan.namaapp

Script ini mengubah file di repository ini. Jalankan pada salinan repo template,
bukan pada repo template aslinya.
EOF
}

die() {
  printf 'Error: %s\n' "$*" >&2
  exit 1
}

warn() {
  printf 'Peringatan: %s\n' "$*" >&2
}

if sed --version >/dev/null 2>&1; then
  SED_INPLACE=(-i)
else
  # BSD/macOS sed requires an explicit backup suffix.
  SED_INPLACE=(-i '')
fi

trim() {
  printf '%s' "$1" | sed 's/^[[:space:]]*//; s/[[:space:]]*$//'
}

xml_escape() {
  printf '%s' "$1" | sed \
    -e 's/&/\&amp;/g' \
    -e 's/</\&lt;/g' \
    -e 's/>/\&gt;/g' \
    -e "s/'/\\\\'/g"
}

sed_replacement_escape() {
  printf '%s' "$1" | sed 's/[\\&|]/\\&/g'
}

sed_pattern_escape() {
  printf '%s' "$1" | sed \
    -e 's/\\/\\\\/g' \
    -e 's/\./\\&/g' \
    -e 's/\[/\\&/g' \
    -e 's/\]/\\&/g' \
    -e 's/\^/\\&/g' \
    -e 's/\$/\\&/g' \
    -e 's/\*/\\&/g' \
    -e 's/|/\\|/g'
}

sanitize_identifier() {
  local value
  value=$(printf '%s' "$1" | LC_ALL=C tr -c 'A-Za-z0-9_ ' ' ')
  value=$(printf '%s' "$value" | awk '{
    for (i = 1; i <= NF; i++) {
      $i = toupper(substr($i, 1, 1)) substr($i, 2)
    }
    print
  }')
  value=${value// /}
  case "$value" in
    [A-Za-z_]*) ;;
    *) value="App$value" ;;
  esac
  [ -n "$value" ] || value=App
  printf '%s' "$value"
}

replace_fixed() {
  local old=$1
  local new=$2
  shift 2

  local files pattern replacement file
  files=$(grep -rlF -- "$old" "$@" 2>/dev/null || true)
  [ -n "$files" ] || return 0

  pattern=$(sed_pattern_escape "$old")
  replacement=$(sed_replacement_escape "$new")
  while IFS= read -r file; do
    [ -f "$file" ] || continue
    sed "${SED_INPLACE[@]}" "s|$pattern|$replacement|g" "$file"
  done <<< "$files"
}

set_string_resource() {
  local file=$1
  local name=$2
  local value=$3
  local escaped

  [ -f "$file" ] || die "File resource tidak ditemukan: $file"
  if ! grep -qF "<string name=\"$name\">" "$file"; then
    die "Resource string '$name' tidak ditemukan di $file"
  fi

  escaped=$(sed_replacement_escape "$(xml_escape "$value")")
  sed "${SED_INPLACE[@]}" \
    "s|\(<string name=\"$name\">\).*\(</string>\)|\1$escaped\2|" \
    "$file"
}

add_positional() {
  if [ -z "$APP_NAME" ]; then
    APP_NAME=$1
  elif [ -z "$NEW_PACKAGE" ]; then
    NEW_PACKAGE=$1
  else
    die "Argumen terlalu banyak: $1"
  fi
}

while [ $# -gt 0 ]; do
  case "$1" in
    -p|--project-name)
      [ $# -ge 2 ] || die "Opsi $1 membutuhkan nilai."
      PROJECT_NAME=$2
      shift 2
      ;;
    -t|--theme-name)
      [ $# -ge 2 ] || die "Opsi $1 membutuhkan nilai."
      THEME_NAME=$2
      shift 2
      ;;
    -k|--keep-screenshots)
      KEEP_SCREENSHOTS=true
      shift
      ;;
    -y|--yes)
      ASSUME_YES=true
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    --)
      shift
      while [ $# -gt 0 ]; do
        add_positional "$1"
        shift
      done
      ;;
    -*)
      die "Opsi tidak dikenal: $1 (gunakan --help)"
      ;;
    *)
      add_positional "$1"
      shift
      ;;
  esac
done

[ -f app/build.gradle.kts ] || die "Jalankan script ini dari dalam repository template."
[ -f settings.gradle.kts ] || die "settings.gradle.kts tidak ditemukan."

if [ -z "$APP_NAME" ]; then
  [ -t 0 ] || die "Nama aplikasi wajib diberikan sebagai argumen."
  read -r -p "Nama aplikasi: " APP_NAME || die "Input dibatalkan."
fi
if [ -z "$NEW_PACKAGE" ]; then
  [ -t 0 ] || die "Package wajib diberikan sebagai argumen."
  read -r -p "Package baru (contoh com.perusahaan.app): " NEW_PACKAGE || die "Input dibatalkan."
fi

APP_NAME=$(trim "$APP_NAME")
NEW_PACKAGE=$(trim "$NEW_PACKAGE")

[ -n "$APP_NAME" ] || die "Nama aplikasi tidak boleh kosong."
if [[ "$APP_NAME" == *'"'* || "$APP_NAME" == *\\* || "$APP_NAME" == *'$'* || "$APP_NAME" == *'%'* ]]; then
  die 'Nama aplikasi tidak boleh mengandung ", \, $, atau %.'
fi
case "$APP_NAME" in
  *$'\n'*|*$'\r'*) die "Nama aplikasi tidak boleh mengandung baris baru." ;;
esac

[[ "$NEW_PACKAGE" =~ ^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$ ]] \
  || die "Package tidak valid: $NEW_PACKAGE. Contoh: com.perusahaan.app"

OLD_PACKAGE=$(awk -F'"' '/^[[:space:]]*namespace[[:space:]]*=/{print $2; exit}' app/build.gradle.kts)
[ -n "$OLD_PACKAGE" ] || die "Tidak bisa mendeteksi namespace dari app/build.gradle.kts."
[ "$NEW_PACKAGE" != "$OLD_PACKAGE" ] || die "Package baru sama dengan package lama."

OLD_APP_NAME=$(awk -F'[<>]' '/<string name="app_name">/{print $3; exit}' app/src/main/res/values/strings.xml)
OLD_APP_NAME=${OLD_APP_NAME:-Template}
OLD_DEBUG_LABEL=$(awk -F'[<>]' '/<string name="launcher_name">/{print $3; exit}' app/src/debug/res/values/strings.xml)
OLD_DEBUG_LABEL=${OLD_DEBUG_LABEL:-"$OLD_APP_NAME (Debug)"}

OLD_THEME_STYLE=$(awk -F'"' '/<style name="Theme\./{print $2; exit}' app/src/main/res/values/themes.xml)
OLD_THEME_STYLE=${OLD_THEME_STYLE:-Theme.Template}
OLD_THEME_NAME=${OLD_THEME_STYLE#Theme.}
OLD_THEME_FN="${OLD_THEME_NAME}Theme"

if [ -n "$THEME_NAME" ]; then
  THEME_NAME=${THEME_NAME%Theme}
  THEME_NAME=$(sanitize_identifier "$THEME_NAME")
else
  THEME_NAME=$(sanitize_identifier "$APP_NAME")
fi
NEW_THEME_STYLE="Theme.$THEME_NAME"
NEW_THEME_FN="${THEME_NAME}Theme"

if [ -z "$PROJECT_NAME" ]; then
  PROJECT_NAME=$APP_NAME
fi
PROJECT_NAME=$(printf '%s' "$PROJECT_NAME" | sed -E 's/[^A-Za-z0-9._-]+/-/g; s/^-+//; s/-+$//')
[ -n "$PROJECT_NAME" ] || PROJECT_NAME=App

OLD_DIR=${OLD_PACKAGE//./\/}
NEW_DIR=${NEW_PACKAGE//./\/}

[ -d "app/src/main/java/$OLD_DIR" ] \
  || die "Folder package lama tidak ditemukan: app/src/main/java/$OLD_DIR"

if [ "$NEW_DIR" != "$OLD_DIR" ]; then
  case "$NEW_DIR" in
    "$OLD_DIR"/*) die "Package baru tidak boleh berada di dalam package lama." ;;
  esac
  case "$OLD_DIR" in
    "$NEW_DIR"/*) die "Package baru tidak boleh menjadi parent package lama." ;;
  esac
fi

for source_root in app/src/main/java app/src/test/java app/src/androidTest/java; do
  if [ -d "$source_root/$OLD_DIR" ] && [ -e "$source_root/$NEW_DIR" ]; then
    die "Target package sudah ada: $source_root/$NEW_DIR"
  fi
done

if [[ "$NEW_PACKAGE" == com.example.* ]]; then
  warn "Package '$NEW_PACKAGE' masih memakai prefix com.example; sebaiknya ganti dengan domain sendiri."
fi

printf '\nRename template:\n'
printf '  Package       : %s -> %s (debug: %s.debug)\n' "$OLD_PACKAGE" "$NEW_PACKAGE" "$NEW_PACKAGE"
printf '  Nama aplikasi : "%s" -> "%s"\n' "$OLD_APP_NAME" "$APP_NAME"
printf '  Project name  : %s\n' "$PROJECT_NAME"
printf '  Theme         : %s -> %s\n' "$OLD_THEME_STYLE" "$NEW_THEME_STYLE"
printf '  Compose theme : %s -> %s\n' "$OLD_THEME_FN" "$NEW_THEME_FN"
printf '\n'

if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  if [ -n "$(git status --porcelain 2>/dev/null)" ]; then
    warn "Working tree belum bersih. Sebaiknya commit atau backup dulu."
  fi
fi

if [ "$ASSUME_YES" != true ]; then
  [ -t 0 ] || die "Gunakan --yes untuk menjalankan tanpa konfirmasi."
  printf 'Lanjut? [y/N] '
  read -r answer || die "Input dibatalkan."
  case "$answer" in
    y|Y|yes|YES) ;;
    *) printf 'Dibatalkan.\n'; exit 0 ;;
  esac
fi

# 1. Move the package directories.
for source_root in app/src/main/java app/src/test/java app/src/androidTest/java; do
  old_path="$source_root/$OLD_DIR"
  new_path="$source_root/$NEW_DIR"
  if [ -d "$old_path" ]; then
    mkdir -p "$(dirname "$new_path")"
    mv "$old_path" "$new_path"
    printf '  pindah %s -> %s\n' "$old_path" "$new_path"
  fi
done

# 2. Update package references (Kotlin, manifest, README, Gradle).
replace_fixed "$OLD_PACKAGE" "$NEW_PACKAGE" app/src app/build.gradle.kts README.md

# 3. Rename the XML theme and the Compose theme function.
replace_fixed "$OLD_THEME_STYLE" "$NEW_THEME_STYLE" app/src
if [ "$OLD_THEME_FN" != "$NEW_THEME_FN" ]; then
  replace_fixed "$OLD_THEME_FN" "$NEW_THEME_FN" app/src
fi

# 4. Update app labels.
set_string_resource app/src/main/res/values/strings.xml app_name "$APP_NAME"
set_string_resource app/src/main/res/values/strings.xml launcher_name "$APP_NAME"
set_string_resource app/src/debug/res/values/strings.xml launcher_name "$APP_NAME (Debug)"

# 5. Update the expected string in the example Robolectric test.
TEST_FILE=$(find app/src/test -name ExampleRobolectricTest.kt -print -quit)
if [ -n "$TEST_FILE" ]; then
  test_line="    assertEquals(\"$APP_NAME\", appName)"
  test_line_escaped=$(sed_replacement_escape "$test_line")
  sed "${SED_INPLACE[@]}" \
    "s|^[[:space:]]*assertEquals(\".*\", appName)$|$test_line_escaped|" \
    "$TEST_FILE"
fi

# 6. Update the Gradle project name.
sed "${SED_INPLACE[@]}" \
  "s|^rootProject\.name = .*|rootProject.name = \"$PROJECT_NAME\"|" \
  settings.gradle.kts

# 7. Update README title, paths and debug label.
if [ -f README.md ]; then
  title_escaped=$(sed_replacement_escape "$APP_NAME")
  sed "${SED_INPLACE[@]}" "1s|^# .*|# $title_escaped|" README.md
  replace_fixed "app/src/main/java/$OLD_DIR" "app/src/main/java/$NEW_DIR" README.md
  replace_fixed "$OLD_THEME_STYLE" "$NEW_THEME_STYLE" README.md
  replace_fixed "$OLD_THEME_FN" "$NEW_THEME_FN" README.md
  replace_fixed "$OLD_DEBUG_LABEL" "$APP_NAME (Debug)" README.md
fi

# 8. Remove old screenshot goldens: package/class path and app label changed.
if [ "$KEEP_SCREENSHOTS" = false ] && [ -d app/src/test/screenshots ]; then
  find app/src/test/screenshots -maxdepth 1 -type f -name '*.png' -delete
fi

# 9. Verify the important replacements.
ACTUAL_NAMESPACE=$(awk -F'"' '/^[[:space:]]*namespace[[:space:]]*=/{print $2; exit}' app/build.gradle.kts)
ACTUAL_APPLICATION_ID=$(awk -F'"' '/^[[:space:]]*applicationId[[:space:]]*=/{print $2; exit}' app/build.gradle.kts)
[ "$ACTUAL_NAMESPACE" = "$NEW_PACKAGE" ] || die "Gagal mengganti namespace."
[ "$ACTUAL_APPLICATION_ID" = "$NEW_PACKAGE" ] || die "Gagal mengganti applicationId."

LEFTOVERS=$(grep -RIlF -- "$OLD_PACKAGE" app/src app/build.gradle.kts README.md 2>/dev/null || true)
if [ -n "$LEFTOVERS" ]; then
  warn "Masih ada referensi package lama:"
  printf '%s\n' "$LEFTOVERS" >&2
fi

printf '\nSelesai.\n'
printf '  Nama aplikasi : %s\n' "$APP_NAME"
printf '  Package       : %s\n' "$NEW_PACKAGE"
printf '  Debug package : %s.debug\n' "$NEW_PACKAGE"
printf '  Theme         : %s / %s\n' "$NEW_THEME_STYLE" "$NEW_THEME_FN"
printf '\n'

if [ "$KEEP_SCREENSHOTS" = true ]; then
  warn "Golden screenshot tidak dihapus. Hapus dan rekam ulang karena nama app/package berubah."
else
  printf 'Golden screenshot lama sudah dihapus. Rekam ulang dengan:\n'
  printf '  ./gradlew recordRoborazziDebug\n'
fi

if [ -f local.properties ] && grep -qE '^RELEASE_' local.properties; then
  warn "local.properties masih berisi RELEASE_* proyek lama. Hapus/ganti dengan keystore proyek baru."
fi

cat <<'EOF'

Langkah berikutnya:
  1. Ganti launcher icon (Android Studio: New > Image Asset).
  2. Buat keystore baru dan isi RELEASE_* di local.properties / secrets CI.
  3. Rekam ulang screenshot di x86_64 atau lewat CI.
  4. Jalankan: ./gradlew clean assembleDebug
  5. Jalankan: ./gradlew assembleRelease (setelah signing baru siap)
  6. Rename folder/repository dan update README jika perlu.
EOF
