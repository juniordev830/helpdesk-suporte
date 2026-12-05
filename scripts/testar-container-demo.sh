#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

imagem=helpdesk-demo:test
docker build --network none --tag "$imagem" .

container=""
limpar() {
  local codigo=$?
  if [[ -n "$container" ]]; then
    if (( codigo != 0 )); then docker logs --tail 80 "$container" >&2 || true; fi
    docker rm -f "$container" >/dev/null || true
  fi
  return "$codigo"
}
trap limpar EXIT

container=$(docker run --detach --read-only --tmpfs /tmp:rw,nosuid,nodev,mode=1777 \
  --cap-drop ALL --security-opt no-new-privileges \
  --publish 127.0.0.1::8080 "$imagem")
publicada=$(docker port "$container" 8080/tcp)
if [[ ! "$publicada" =~ ^127\.0\.0\.1:[1-9][0-9]*$ ]]; then
  printf 'Porta não publicada exclusivamente em loopback: %s\n' "$publicada" >&2
  exit 1
fi
[[ "$(docker exec "$container" id -u)" == "10001" ]]

url="http://$publicada/api/demo/indicadores"
padrao=$(curl --noproxy '*' --silent --show-error --fail --max-time 5 \
  --retry 20 --retry-delay 1 --retry-max-time 40 --retry-all-errors "$url")
seguinte=$(curl --noproxy '*' --silent --show-error --fail --max-time 5 "$url?data=2026-01-07")
invalida=$(curl --noproxy '*' --silent --show-error --max-time 5 --output /dev/null \
  --write-out '%{http_code}' "$url?data=2026-02-31")
python3 - "$padrao" "$seguinte" "$invalida" <<'PY'
import json
import sys

for documento, data, vencidos in (
    (sys.argv[1], "2026-01-06", 1),
    (sys.argv[2], "2026-01-07", 2),
):
    resposta = json.loads(documento)
    esperado = {
        "dataReferencia": data,
        "total": 3,
        "abertos": 1,
        "emAtendimento": 1,
        "resolvidos": 1,
        "vencidos": vencidos,
    }
    if any(resposta.get(chave) != valor for chave, valor in esperado.items()):
        sys.exit(f"Indicadores diferentes da amostra para {data}: {resposta}")
if sys.argv[3] != "400":
    sys.exit(f"Data inválida deveria retornar 400, recebeu {sys.argv[3]}")
print("Contêiner sem root em loopback; indicadores e data inválida conferidos.")
PY
