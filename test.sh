#!/bin/bash
set -eu
cd "$(dirname "$0")"
mkdir -p build/check
javac --release 17 -d build/check shared/ScanBudget.java tests/Budget.java shared/Gesture.java shared/SyncWindow.java tests/SyncCheck.java shared/Reconcile.java tests/Cadence.java tests/Jitter.java tests/PairGrid.java tests/Recovery.java tests/Check.java tests/Replay.java
java -cp build/check io.github.etiennebbeaulac.indexkey.Check tests/data/*.tsv
java -cp build/check io.github.etiennebbeaulac.indexkey.Replay tests/pixel/*.tsv
java -cp build/check io.github.etiennebbeaulac.indexkey.Recovery
java -cp build/check io.github.etiennebbeaulac.indexkey.PairGrid
java -cp build/check io.github.etiennebbeaulac.indexkey.Jitter
java -cp build/check io.github.etiennebbeaulac.indexkey.Cadence
java -cp build/check io.github.etiennebbeaulac.indexkey.SyncCheck
java -cp build/check io.github.etiennebbeaulac.indexkey.Budget
