#!/usr/bin/env bash
# Exécute les tests des règles de sécurité contre l'émulateur Firestore.
#
# L'émulateur exige un JDK 21 ou supérieur, tandis que la compilation Android
# utilise le JDK 17 : on surcharge donc JAVA_HOME pour cette commande seulement.
set -euo pipefail
cd "$(dirname "$0")"

JDK="${CORNER_EMULATOR_JDK:-$HOME/.sdkman/candidates/java/23.0.2-amzn}"
if [ ! -x "$JDK/bin/java" ]; then
  echo "JDK 21+ introuvable. Définissez CORNER_EMULATOR_JDK." >&2
  exit 1
fi

[ -d rules-test/node_modules ] || (cd rules-test && npm install --no-audit --no-fund)

JAVA_HOME="$JDK" PATH="$JDK/bin:$PATH" \
  firebase emulators:exec --only firestore --project demo-corner \
    "node --test rules-test/rules.test.js"
