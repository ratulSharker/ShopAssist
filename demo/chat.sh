#!/bin/bash
# usage: chat.sh CUSTOMER 'message' [json-extra]   |  chat.sh CUSTOMER --approve|--decline | --reset
C=$1; shift
case "$1" in
  --reset) curl -s -XPOST localhost:8080/api/reset -H "X-Customer-Id: $C" -H 'Content-Type: application/json' -d '{}'; echo; exit;;
  --approve) B='{"approved":true}'; P=/api/chat/decision;;
  --decline) B='{"approved":false}'; P=/api/chat/decision;;
  *) B=$(python3 -c 'import json,sys; d={"message":sys.argv[1]}; d.update(json.loads(sys.argv[2])); print(json.dumps(d))' "$1" "${2:-{\}}"); P=/api/chat;;
esac
curl -s -XPOST localhost:8080$P -H "X-Customer-Id: $C" -H 'Content-Type: application/json' -d "$B" | python3 -c '
import json,sys; d=json.load(sys.stdin)
if "reply" not in d: print(d); sys.exit()
print("REPLY:", d["reply"]); print("PENDING:", d["pending"]); print("TIME: %.1fs" % (d["millis"]/1000))
for e in d["events"]: print("  [%s] %s :: %s" % (e["type"], e["title"], e["detail"][:120].replace("\n"," ")))'
