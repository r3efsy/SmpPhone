#!/bin/bash
J=$(ls ~/.gradle/caches/fabric-loom/26.2/minecraft-client*.jar | head -1)
echo "=== shield files"; unzip -l $J | grep -i shield
for f in assets/minecraft/items/shield.json assets/minecraft/models/item/shield.json assets/minecraft/models/item/shield_blocking.json version.json; do echo "=== $f"; unzip -p $J $f 2>/dev/null || unzip -p $(ls ~/.gradle/caches/fabric-loom/26.2/*.jar | tr '\n' ' ') $f 2>/dev/null; done
find ~/.gradle/caches/fabric-loom -name '*.jar' | head; 
