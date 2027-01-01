#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mods=${BLACK_BOX_MODS:-"$(cd .. && pwd)"}
patch="$mods/! PatchLib ! -1.1.2/jars"
dcr="$mods/Detailed Combat Results-6.0.2/jars/StarSectorDetailedCombatResults.jar"
cp="$mods/../Contents/Resources/Java/*:$mods/MagicLib-1.6.4/jars/*:$dcr:$mods/Diable Avionics Original Flavor/jars/*:$mods/LazyLib-3.0.0/jars/*:$patch/PatchLibAPI.jar:$mods/LunaLib-2.1.0/jars/*"
compile=(javac --release 17 -proc:none -implicit:none -sourcepath '' -encoding UTF-8)
mod_jar() {
  local jar
  for jar in "$mods"/*/jars/"$1"; do
    if [[ -f "$jar" && -f "${jar%/jars/*}/mod_info.json" ]]; then
      echo "$jar"
      return
    fi
  done
  return 1
}

test_dependency() {
  if mod_jar "$1"; then return; fi
  "${compile[@]}" -cp "$cp" -d "$work/$2" "tests/$2/"*.java >&2 || return 1
  echo "$work/$2"
}

# These mods are optional in game. The compiler needs their classes or the local test stand-ins.
if [[ -d tests ]]; then
  "${compile[@]}" -cp "$cp" -d "$work/tania" tests/tania/*.java
  "${compile[@]}" -cp "$cp" -d "$work/swp" tests/swp/*.java
  kolcp=$(test_dependency KnightsOfSelkie.jar kol)
  hmicp=$(test_dependency HMI.jar hmi)
  bultachcp=$(test_dependency ORKS.jar bultach)
  compilecp="$cp:$work/tania:$work/swp:$kolcp:$hmicp:$bultachcp"
else
  echo "Building without local tests."
  compilecp="$cp"
  for name in tania.jar SWP.jar KnightsOfSelkie.jar HMI.jar ORKS.jar; do
    jar=$(mod_jar "$name") || { echo "Missing $name in $mods. Required to compile from source." >&2; exit 1; }
    compilecp="$compilecp:$jar"
  done
fi
find src -name '*.java' > "$work/sources"
"${compile[@]}" -cp "$compilecp" -d "$work/classes" @"$work/sources"
jar cf "$work/black-box.jar" -C "$work/classes" .
if [ -d tests ]; then
  if [[ -z "${TEST_JAVA:-}" && -x /usr/libexec/java_home ]]; then
    home=$(/usr/libexec/java_home -v 17 -F 2>/dev/null || true)
    if [[ -n "$home" ]]; then TEST_JAVA="$home/bin/java"; fi
  fi
  run=("${TEST_JAVA:-java}" -ea "-Dcom.fs.starfarer.settings.paths.logs=$work" "-Dlog4j.configuration=file:$work/log.properties")
  cp tests/log.properties "$work/log.properties"
  cp="$work/black-box.jar:$cp:$patch/PatchLibAgent.jar"
  "${compile[@]}" -cp "$cp" -d "$work/tests" tests/*.java
  cp="$work/tests:$cp"
  "${run[@]}" -cp "$cp" blackbox.Tests "$@"
  "${run[@]}" -cp "$cp:$mods/LazyLib-3.0.0/jars/internal/Kotlin-Runtime.jar" blackbox.ExportTests
  "${run[@]}" -cp "$cp" blackbox.KolTests "${kolcp%/jars/*}" >"$work/kol.log" 2>&1 || {
    cat "$work/kol.log"
    exit 1
  }
  tail -1 "$work/kol.log"
  "${compile[@]}" -cp "$cp:$work/swp" -d "$work/ibb" tests/ibb/*.java
  "${run[@]}" -cp "$work/ibb:$work/swp:$cp" blackbox.IbbTests >"$work/ibb.log" 2>&1 || {
    cat "$work/ibb.log"
    exit 1
  }
  tail -1 "$work/ibb.log"
  # Check the picker without the mod, then exercise its installed fleet builders.
  test_encounters() {
    local suite=$1 dependency=$2
    "${run[@]}" -cp "$work/ibb:$cp" "blackbox.$suite" >"$work/$suite.log" 2>&1 || {
      cat "$work/$suite.log"
      exit 1
    }
    tail -1 "$work/$suite.log"
    if [[ -f "$dependency" ]]; then
      "${run[@]}" -cp "$work/ibb:$cp:$dependency" "blackbox.$suite" "${dependency%/jars/*}" >"$work/$suite.log" 2>&1 || {
        cat "$work/$suite.log"
        exit 1
      }
      tail -1 "$work/$suite.log"
    fi
  }
  test_encounters HmiTests "$hmicp"
  test_encounters BultachTests "$bultachcp"
  # Missing optional classes and a changed boss are expected in these tests.
  for kept in 7 6 0; do
    if [[ "$kept" == 6 ]]; then
      rm "$work/tania/data/scripts/headache_rulescmd/tania_Spawn_Final_Boss.class"
    fi
    if [[ "$kept" == 0 ]]; then tania=""; else tania=":$work/tania"; fi
    "${run[@]}" -cp "$work/ibb:$cp$tania" blackbox.TaniaTests "$kept" >"$work/tania.log" 2>&1 || {
      cat "$work/tania.log"
      exit 1
    }
    tail -1 "$work/tania.log"
  done
  "${run[@]}" -cp "$cp" blackbox.dcr.MetricTest
  "${run[@]}" -cp "$cp" blackbox.dcr.EmpRegression
  # RC10 needs verification disabled. Its XStream converters initialise when DCR saves a campaign result.
  "${run[@]}" -Xverify:none --add-opens=java.base/java.util=ALL-UNNAMED --add-opens=java.base/java.lang.reflect=ALL-UNNAMED \
      --add-opens=java.base/java.text=ALL-UNNAMED --add-opens=java.desktop/java.awt.font=ALL-UNNAMED \
      "-Dcom.fs.starfarer.settings.paths.saves=$work/saves" "-javaagent:$patch/PatchLibAgent.jar" -cp "$cp" \
      blackbox.dcr.PatchTest "$dcr" "$work/black-box.jar" "$mods/../Contents/Resources/Java/starfarer_obf.jar" >"$work/hooks.log" 2>&1 || {
    cat "$work/hooks.log"
    exit 1
  }
  for hook in 'CampaignState on method processInput' 'CombatEngine on method preCombat' 'CombatState on method showDeployDialog' \
              'CombatState on method setAutopilot' 'DamageDetector on method complete' \
              'CombatResult on method setWeaponDamages' 'IntelCombatReport on method buildSummaryStatsTable' \
              'IntelCombatReport on method getDataIfExists' \
              'CombatDataExporter on method toTsv' 'CombatDataExporter on method export' \
              'SerializationManager on method saveCombatResult' 'SerializationManager on method saveCombatResults'; do
    if ! grep -F 'Installed a hook patch site' "$work/hooks.log" | grep -F "$hook" >/dev/null; then
      cat "$work/hooks.log"
      echo "Missing PatchLib hook: $hook" >&2
      exit 1
    fi
  done
  if ! grep -F 'Installed a redirect patch site at com.fs.starfarer.campaign.CampaignState' "$work/hooks.log" | grep -F 'startBattle' >/dev/null; then
    cat "$work/hooks.log"
    echo "Missing Black Box combat shortcut" >&2
    exit 1
  fi
  if [[ $(grep -Fc 'Installed a redirect patch site at com.fs.starfarer.campaign.CampaignState on method prepare ' "$work/hooks.log") -ne 2 ]]; then
    cat "$work/hooks.log"
    echo "Expected both RC10 campaign history redirects" >&2
    exit 1
  fi
  if [[ $(grep -Fc 'Installed a redirect patch site at com.fs.starfarer.combat.ai.admiral.' "$work/hooks.log") -ne 2 ]]; then
    cat "$work/hooks.log"
    echo "Expected both RC10 Deploy All redirects" >&2
    exit 1
  fi
  awk '/^Campaign DCR summary/ {print} END {print}' "$work/hooks.log"
  echo 'Observer, Deploy All, objectives, DCR reports and EMP patches passed in the merged jar.'
fi
mv "$work/black-box.jar" jars/black-box.jar
