#!/usr/bin/env bash
# Live probe: prints HTTP status, content type, size and a sniff of each candidate source.
UA_APP='DealHunter/1.1'
UA_MOB='Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36'
while read -r url; do
  [ -z "$url" ] && continue
  for ua in "$UA_APP" "$UA_MOB"; do
    out=$(curl -sL -m 25 --compressed -A "$ua" -H 'Accept: */*' -H 'Accept-Language: en-US,en;q=0.9' -o /tmp/body -w '%{http_code} %{content_type} %{size_download}' "$url")
    sniff=$(head -c 300 /tmp/body | tr -d '\n\r' | cut -c1-160)
    items=$(grep -o '<item>\|<entry>\|"compare_at_price"\|"kind": *"t3"\|"kind":"t3"' /tmp/body | wc -l)
    echo "[$([ "$ua" = "$UA_APP" ] && echo app || echo mob)] $out items=$items $url :: $sniff"
  done
done < "${1:-tools/probe_urls.txt}"
