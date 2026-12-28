#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mods=${FLEET_TRIALS_MODS:-"$(cd .. && pwd)"}
patch="$mods/! PatchLib ! -1.1.2/jars"
dcr="$mods/Detailed Combat Results-6.0.2/jars/StarSectorDetailedCombatResults.jar"
cp="$mods/../Contents/Resources/Java/*:$mods/MagicLib-1.6.4/jars/*:$dcr:$mods/Diable Avionics Original Flavor/jars/*:$mods/LazyLib-3.0.0/jars/*:$patch/PatchLibAPI.jar:$mods/LunaLib-2.1.0/jars/*"
compile=(javac --release 17 -proc:none -implicit:none -sourcepath '' -encoding UTF-8)
# Compile against the builder signatures even if Tania changes or isn't installed.
# Never put these stand-ins in the mod jar.
"${compile[@]}" -cp "$cp" -d "$work/tania" tests/tania/*.java
find src -name '*.java' > "$work/sources"
"${compile[@]}" -cp "$cp:$work/tania" -d "$work/classes" @"$work/sources"
jar cf "$work/trials.jar" -C "$work/classes" .
if [ -d tests ]; then
  if [[ -z "${TEST_JAVA:-}" && -x /usr/libexec/java_home ]]; then
    home=$(/usr/libexec/java_home -v 17 -F 2>/dev/null || true)
    if [[ -n "$home" ]]; then TEST_JAVA="$home/bin/java"; fi
  fi
  run=("${TEST_JAVA:-java}" -ea "-Dcom.fs.starfarer.settings.paths.logs=$work" "-Dlog4j.configuration=file:$work/log.properties")
  cp tests/log.properties "$work/log.properties"
  cp="$work/trials.jar:$cp:$patch/PatchLibAgent.jar"
  "${compile[@]}" -cp "$cp" -d "$work/tests" tests/*.java
  cp="$work/tests:$cp"
  "${run[@]}" -cp "$cp" fleettrials.Tests "$@"
  "${run[@]}" -cp "$cp" fleettrials.ExportTests
  # Missing optional classes and a changed boss are expected in these tests.
  for kept in 7 6 0; do
    if [[ "$kept" == 6 ]]; then
      rm "$work/tania/data/scripts/headache_rulescmd/tania_Spawn_Final_Boss.class"
    fi
    if [[ "$kept" == 0 ]]; then tania=""; else tania=":$work/tania"; fi
    "${run[@]}" -cp "$cp$tania" fleettrials.TaniaTests "$kept" >"$work/tania.log" 2>&1 || {
      cat "$work/tania.log"
      exit 1
    }
    tail -1 "$work/tania.log"
  done
  "${run[@]}" -cp "$cp" fleettrials.dcr.MetricTest
  "${run[@]}" -cp "$cp" fleettrials.dcr.EmpRegression
  # The obfuscated RC10 engine uses field names rejected by standard JVM verification. Match its launcher for this test.
  "${run[@]}" -Xverify:none "-javaagent:$patch/PatchLibAgent.jar" -cp "$cp" fleettrials.dcr.PatchTest "$dcr" "$work/trials.jar" >"$work/hooks.log" 2>&1 || {
    cat "$work/hooks.log"
    exit 1
  }
  for hook in 'CombatEngine on method preCombat' 'CombatState on method showDeployDialog' \
              'CombatState on method setAutopilot' 'DamageDetector on method complete' \
              'CombatResult on method setWeaponDamages' 'IntelCombatReport on method buildSummaryStatsTable' \
              'CombatDataExporter on method toTsv'; do
    if ! grep -F 'Installed a hook patch site' "$work/hooks.log" | grep -F "$hook" >/dev/null; then
      cat "$work/hooks.log"
      echo "Missing PatchLib hook: $hook" >&2
      exit 1
    fi
  done
  if [[ $(grep -Fc 'Installed a redirect patch site at com.fs.starfarer.combat.ai.admiral.' "$work/hooks.log") -ne 2 ]]; then
    cat "$work/hooks.log"
    echo "Expected both RC10 Deploy All redirects" >&2
    exit 1
  fi
  echo 'Observer, Deploy All, DCR reports and EMP patches passed in the merged jar.'
fi
mv "$work/trials.jar" jars/fleet-trials.jar
