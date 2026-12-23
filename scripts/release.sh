#!/bin/zsh
# Выпуск Вахтёра с самообновлением: подписанный APK → GitHub Release → update.json в main.
# Нужны в local.properties: vahter.release.storeFile/storePassword/keyAlias/keyPassword и vahter.update.repo=владелец/имя.
#   scripts/release.sh "Что нового — одной строкой"
# Телефоны с этим выпуском увидят обновление при следующем открытии приложения (не чаще раза в сутки) или в «О программе».
set -euo pipefail
cd "${0:A:h}/.."
notes="${1:?Что нового: scripts/release.sh \"текст\"}"
repo=$(grep '^vahter.update.repo=' local.properties | cut -d= -f2- | tr -d ' ')
[[ -n "$repo" ]] || { echo "нет vahter.update.repo в local.properties"; exit 1; }
grep -q '^vahter.release.storeFile=' local.properties || { echo "нет ключа подписи в local.properties"; exit 1; }
[[ -z "$(git status --porcelain -- app)" ]] || { echo "в app/ есть несохранённые правки — сначала коммит"; exit 1; }

export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
./gradlew -q assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
ver=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
code=$(echo "$ver" | awk -F. '{ printf "%d", $1*10000 + $2*100 + $3 }')
out="/tmp/vahter-$ver.apk"; cp "$apk" "$out"
sha=$(shasum -a 256 "$out" | cut -d' ' -f1); size=$(stat -f%z "$out")

gh release create "v$ver" "$out" --repo "$repo" --title "Вахтёр $ver" --notes "$notes"
python3 -I - "$ver" "$code" "$repo" "$sha" "$size" "$notes" > update.json <<'EOF'
import json, sys
ver, code, repo, sha, size, notes = sys.argv[1:]
print(json.dumps({"version": ver, "versionCode": int(code),
    "apk": {"url": f"https://github.com/{repo}/releases/download/v{ver}/vahter-{ver}.apk", "sha256": sha, "size": int(size)},
    "notes": {"ru": notes}}, ensure_ascii=False, indent=2))
EOF
rm -f "$out"
git add update.json && git commit -q -m "update.json: $ver" && git push -q "https://github.com/$repo.git" HEAD:main   # свой репозиторий, не origin автора
echo "Выпущено $ver ($code), sha256 $sha"
