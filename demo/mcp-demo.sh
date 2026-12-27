#!/bin/bash
# Talks to ShopAssist's MCP server exactly like an MCP client would (no Node/npm needed).
# 1) initialize  2) tools/list  3) call a public tool  4) call a customer tool (refused: no logged-in user)
URL=${1:-http://localhost:8080/mcp}
H=(-H "Content-Type: application/json" -H "Accept: application/json, text/event-stream")
HDR=$(mktemp)
curl -s -D "$HDR" -o /dev/null -XPOST "$URL" "${H[@]}" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"jdc-demo","version":"1"}}}'
SID=$(grep -i '^mcp-session-id' "$HDR" | awk '{print $2}' | tr -d '\r'); rm -f "$HDR"
curl -s -o /dev/null -XPOST "$URL" "${H[@]}" -H "Mcp-Session-Id: $SID" -d '{"jsonrpc":"2.0","method":"notifications/initialized"}'
rpc() { curl -s -XPOST "$URL" "${H[@]}" -H "Mcp-Session-Id: $SID" -d "$1" | sed -n 's/^data: *//p'; }
echo "== Tools this MCP server offers:"
rpc '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' | python3 -c 'import sys,json
for t in json.loads(sys.stdin.read())["result"]["tools"]: print("  -", t["name"])'
echo; echo "== searchProducts(\"headphones\")  (public data):"
rpc '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"searchProducts","arguments":{"query":"headphones"}}}' \
  | python3 -c 'import sys,json; print("  ", json.loads(sys.stdin.read())["result"]["content"][0]["text"][:200])'
echo; echo "== getOrderDetails(\"ORD-1024\")  (needs a logged-in customer):"
rpc '{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"getOrderDetails","arguments":{"orderId":"ORD-1024"}}}' \
  | python3 -c 'import sys,json; r=json.loads(sys.stdin.read())["result"]; print("  ", r["content"][0]["text"], "(isError=%s)" % r.get("isError"))'
