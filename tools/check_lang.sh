#!/usr/bin/env bash
# Checks echo_of_the_deep lang keys: used in code (literal + derived from registries) must exist in en_us and ru_ru,
# and both files must have identical key sets. Run from anywhere. Exit 1 on any problem.
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$ROOT/src/main/java/dev/echoofthedeep"
LANG_DIR="$ROOT/src/main/resources/assets/echo_of_the_deep/lang"
T="$(mktemp -d)"
keys() { grep -oE '^[[:space:]]*"[^"]+"[[:space:]]*:' "$1" | sed -E 's/^[[:space:]]*"//; s/"[[:space:]]*:$//' | sort -u; }
keys "$LANG_DIR/en_us.json" > "$T/en"
keys "$LANG_DIR/ru_ru.json" > "$T/ru"
reg() { grep -hoE "$2\.register\([[:space:]]*\"[a-z0-9_]+\"" "$SRC/registry/$1" | sed -E 's/.*"([a-z0-9_]+)"/\1/'; }
{
  # literal keys anywhere in code, e.g. "message.echo_of_the_deep.foo"
  grep -rhoE '"[a-z_]+\.echo_of_the_deep\.[a-z0-9_.]+"' "$SRC" | tr -d '"'
  # keys derived from registry names
  for id in $(reg AddonSpells.java SPELLS); do echo "spell.echo_of_the_deep.$id"; echo "spell.echo_of_the_deep.$id.guide"; done
  for id in $(reg AddonEffects.java EFFECTS); do echo "effect.echo_of_the_deep.$id"; done
  for id in $(reg AddonEntities.java ENTITY_TYPES); do echo "entity.echo_of_the_deep.$id"; done
  for id in $(reg AddonItems.java ITEMS); do echo "item.echo_of_the_deep.$id"; done
} | sort -u > "$T/used"
rc=0
for l in en ru; do
  m=$(comm -23 "$T/used" "$T/$l")
  if [ -n "$m" ]; then echo "Missing in $l:"; echo "$m"; rc=1; fi
done
d=$(comm -3 "$T/en" "$T/ru")
if [ -n "$d" ]; then echo "Key sets differ (left=en only, right=ru only):"; echo "$d"; rc=1; fi
echo "used keys: $(wc -l < "$T/used" | tr -d ' '), en: $(wc -l < "$T/en" | tr -d ' '), ru: $(wc -l < "$T/ru" | tr -d ' ')"
[ $rc -eq 0 ] && echo "OK"
exit $rc
