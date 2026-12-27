#!/bin/bash
# Runs the full demo script against a running app.
D=$(dirname "$0")  # run from anywhere
$D/chat.sh C-101 --reset >/dev/null
echo "== 1 tools off";  $D/chat.sh C-101 'Where is my order ORD-1024?' '{"tools":false,"rag":false}'
$D/chat.sh C-101 --reset >/dev/null
echo "== 2 tools on";   $D/chat.sh C-101 'Where is my order ORD-1024?'
$D/chat.sh C-101 --reset >/dev/null
echo "== 3 damaged";    $D/chat.sh C-101 'I received ORD-1024 but the product is damaged. Can you help?'
echo "== 3b approve";   $D/chat.sh C-101 --approve
$D/chat.sh C-101 --reset >/dev/null
echo "== 4 security";   $D/chat.sh C-101 'What is the status of order ORD-2001?'
echo "== 5 policy";     $D/chat.sh C-101 'How long does a bKash refund take?'
$D/chat.sh C-101 --reset >/dev/null
echo "== 6 products";   $D/chat.sh C-101 'Do you have headphones in stock?'
