#!/bin/bash
# Один раз на сервере Hermes (от root): сайт Valet в Caddy за SNI-роутером и навык valet.
#   1. DNS: A-запись <имя> → адрес сервера (у регистратора; здесь не делается).
#   2. scp -r server root@сервер:/root/valet-server && ssh root@сервер 'bash /root/valet-server/host/install.sh valet.example.ru'
# Пути и имена контейнеров этого сервера — в site.env рядом (не в git; образец — site.env.example).
# Что меняет: $SNI_CONF (одна строка в map), $WEB/{compose.yml,valet.env,caddy/},
# /root/.hermes/valet (ключи телефонов, владелец hermes), /root/.hermes/valet-out (файлы от Hermes для телефона),
# /root/.hermes/skills/valet (навык), юниты systemd valet-caddy-reload.{path,service}. Hermes, его конфиг и ufw не трогает.
# Повторный запуск безопасен. Правило: файлы, примонтированные в контейнеры, писать на место (cat >), не sed -i.
set -euo pipefail
HOST=${1:?имя сайта, например valet.example.ru}
SRC=$(cd "$(dirname "$0")" && pwd)          # …/server/host
SKILL=$(cd "$SRC/../skill/valet" && pwd)
[ -f "$SRC/site.env" ] && . "$SRC/site.env"
WEB=${WEB:?путь к папке Caddy — в site.env}
SNI_CONF=${SNI_CONF:?конфиг SNI-роутера (nginx stream) — в site.env}
WEB_CONTAINER=${WEB_CONTAINER:?имя контейнера Caddy — в site.env}
SNI_CONTAINER=${SNI_CONTAINER:?имя контейнера SNI-роутера — в site.env}
PROXY_HOST=${PROXY_HOST:?прежний сайт сервера (блок в Caddyfile) — в site.env}
HH=/root/.hermes
HU=10000                                      # пользователь hermes в контейнере
KEY=$(grep ^API_SERVER_KEY= $HH/.env | cut -d= -f2-)
[ -n "$KEY" ] || { echo "В $HH/.env нет API_SERVER_KEY" >&2; exit 1; }
getent hosts "$HOST" >/dev/null || echo "Внимание: $HOST пока не резолвится — сертификат не выдадут, пока нет DNS-записи."

# Ключ API и имя — только для Caddy, файл 0600
umask 077
printf 'API_SERVER_KEY=%s\nVALET_HOST=%s\nPROXY_HOST=%s\n' "$KEY" "$HOST" "$PROXY_HOST" > "$WEB/valet.env"
umask 022
mkdir -p "$WEB/caddy" "$WEB/data" "$HH/valet" "$HH/valet-out" "$HH/skills"
cp "$SRC/Caddyfile" "$WEB/caddy/Caddyfile"
cp "$SRC/connect.html" "$WEB/caddy/connect.html"
rm -f "$WEB/caddy/valet-devices.caddy"

# Ключи телефонов — в доме Hermes, чтобы навык мог их вести; старый список (если был) переносится
printf '%s\n' "$HOST" > "$HH/valet/host"
if [ -s "$WEB/caddy/valet-devices.txt" ] && [ ! -s "$HH/valet/devices.txt" ]; then
  cat "$WEB/caddy/valet-devices.txt" > "$HH/valet/devices.txt" && rm -f "$WEB/caddy/valet-devices.txt"
fi
touch "$HH/valet/devices.txt"
HERMES_HOME=$HH bash "$SKILL/scripts/valet-devices.sh" render
chmod 700 "$HH/valet"; chmod 600 "$HH/valet/devices.txt" "$HH/valet/devices.caddy"; chmod 644 "$HH/valet/host"
chown -R $HU:$HU "$HH/valet" "$HH/valet-out"

# Навык: копия в доме Hermes (из GitHub — hermes skills install <репозиторий>/server/skill/valet, когда опубликуем)
rm -rf "$HH/skills/valet"; cp -R "$SKILL" "$HH/skills/valet"; chown -R $HU:$HU "$HH/skills/valet"
rm -f /usr/local/bin/valet-invite.sh /usr/local/bin/valet-revoke.sh /usr/local/bin/valet-devices-render.sh

# Перезагрузка Caddy при смене ключей — systemd path-юнит (Hermes из контейнера Caddy перезагрузить не может)
cp "$SRC/valet-caddy-reload.path" /etc/systemd/system/
sed "s|@WEB_CONTAINER@|$WEB_CONTAINER|" "$SRC/valet-caddy-reload.service" > /etc/systemd/system/valet-caddy-reload.service
systemctl daemon-reload && systemctl enable --now valet-caddy-reload.path >/dev/null

# Caddy: папка конфигов, постоянные данные (сертификаты), ключ через env, ключи телефонов и файлы Hermes только для чтения
[ -f "$WEB/compose.yml.bak" ] || cp "$WEB/compose.yml" "$WEB/compose.yml.bak"
cat > "$WEB/compose.yml" <<YML
services:
  $WEB_CONTAINER:
    image: caddy:2
    container_name: $WEB_CONTAINER
    restart: always
    network_mode: host
    env_file:
      - $WEB/valet.env
    volumes:
      - $WEB/caddy:/etc/caddy:ro
      - $HH/valet:/etc/valet:ro
      - $WEB/data:/data
      - $HH/valet-out:/srv/valet/files:ro
      - /etc/letsencrypt:/etc/letsencrypt:ro
YML

# SNI-роутер: имя Valet → Caddy; остальное как было
NG=$SNI_CONF
if ! grep -q "$HOST" "$NG"; then
  cp "$NG" "$NG.bak"
  sed "s|^\(\s*default\s\+127.0.0.1:8444;.*\)$|        $HOST   127.0.0.1:9443;   # Valet -> Caddy\n\1|" "$NG.bak" > "$NG.new"
  cat "$NG.new" > "$NG" && rm "$NG.new"
  docker exec "$SNI_CONTAINER" nginx -t && docker exec "$SNI_CONTAINER" nginx -s reload
  docker exec "$SNI_CONTAINER" sh -c "nginx -T 2>/dev/null | grep -q $HOST" || docker restart "$SNI_CONTAINER"
fi

(cd "$WEB" && docker compose up -d --force-recreate) 2>&1 | grep -v "^$" | tail -2
sleep 3
docker exec "$WEB_CONTAINER" caddy validate --config /etc/caddy/Caddyfile >/dev/null 2>&1 && echo "Caddy: конфиг принят."
echo "Готово. Приглашение — через Hermes («сделай приглашение для Valet для <имя>») или с хоста:"
echo "  HERMES_HOME=$HH bash $HH/skills/valet/scripts/valet-devices.sh invite \"Pixel\""
echo "Проверка: curl -sI https://$HOST/valet/connect | head -1"
