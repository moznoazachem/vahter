#!/bin/zsh
# Выпуск Вахтёра с самообновлением: подписанный APK → GitHub Release → update.json в main.
# Нужны в local.properties: vahter.release.storeFile/storePassword/keyAlias/keyPassword и vahter.update.repo=владелец/имя.
#   scripts/release.sh "Что нового — одной строкой"
# Телефоны увидят выпуск при следующем открытии приложения (не чаще раза в сутки) или сразу в «О программе».
# Повторный запуск после сбоя безопасен: выпуск дозаливается, update.json пишется последним.
set -euo pipefail
cd "${0:A:h}/.."
notes="${1:?Что нового: scripts/release.sh \"текст\"}"
prop() { grep "^$1=" local.properties 2>/dev/null | head -1 | cut -d= -f2- | tr -d ' ' || true; }
repo=$(prop vahter.update.repo)
[[ -n "$repo" ]] || { echo "нет vahter.update.repo=владелец/имя в local.properties"; exit 1; }
[[ -n "$(prop vahter.release.storeFile)$(prop vahter.release.keyProps)" ]] || { echo "нет ключа подписи (vahter.release.*) в local.properties"; exit 1; }
[[ -z "$(git status --porcelain -- app)" ]] || { echo "в app/ есть несохранённые правки — сначала коммит"; exit 1; }

ver=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
code=$(echo "$ver" | awk -F. '{ printf "%d", $1*10000 + $2*100 + $3 }')
# Номер должен быть больше опубликованного, иначе телефоны выпуск не увидят, а update.json откатится назад.
live=$(gh api "repos/$repo/contents/update.json" --jq .content 2>/dev/null | base64 -d 2>/dev/null | python3 -I -c 'import json,sys; print(json.load(sys.stdin)["versionCode"])' 2>/dev/null || echo 0)
(( code > live )) || { echo "версия $ver ($code) не больше опубликованной ($live): поднимите versionName в app/build.gradle.kts"; exit 1; }

export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
./gradlew -q assembleRelease
tmp=$(mktemp -d); out="$tmp/vahter-$ver.apk"; trap 'rm -rf "$tmp"' EXIT
cp app/build/outputs/apk/release/app-release.apk "$out"
sha=$(shasum -a 256 "$out" | cut -d' ' -f1); size=$(stat -f%z "$out")

if gh release view "v$ver" --repo "$repo" >/dev/null 2>&1; then
  gh release upload "v$ver" "$out" --repo "$repo" --clobber      # после сбоя: заменить файл тем, что собрали сейчас
else
  gh release create "v$ver" "$out" --repo "$repo" --title "Вахтёр $ver" --notes "$notes"
fi

# update.json — одним файлом через API, без истории ветки; последним, когда APK уже лежит в выпуске.
python3 -I - "$ver" "$code" "$repo" "$sha" "$size" "$notes" > "$tmp/update.json" <<'EOF'
import json, sys
ver, code, repo, sha, size, notes = sys.argv[1:]
print(json.dumps({"version": ver, "versionCode": int(code),
    "apk": {"url": f"https://github.com/{repo}/releases/download/v{ver}/vahter-{ver}.apk", "sha256": sha, "size": int(size)},
    "notes": {"ru": notes}}, ensure_ascii=False, indent=2))
EOF
old=$(gh api "repos/$repo/contents/update.json" --jq .sha 2>/dev/null || true)
gh api -X PUT "repos/$repo/contents/update.json" -f message="update.json: $ver" -f content="$(base64 < "$tmp/update.json")" ${old:+-f sha="$old"} >/dev/null
cp "$tmp/update.json" update.json   # локальная копия — для истории; коммит по желанию
echo "Выпущено $ver ($code), sha256 $sha"
