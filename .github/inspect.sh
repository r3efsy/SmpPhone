#!/bin/bash
J=~/.gradle/caches/fabric-loom/26.2/minecraft-client.jar
CP=$J:$(find ~/.gradle/caches -name 'joml*.jar' | head -1)
echo "=== Camera"; javap -p -cp "$CP" net.minecraft.client.Camera | grep -v 'lambda\$' | head -60
echo "=== Camera.setup code"; javap -c -p -cp "$CP" net.minecraft.client.Camera | awk '/void setup\(|void update\(|void alignWithEntity|void tick/,/^$/' | grep -E 'invoke|ldc|fconst|Method|void ' | head -50
echo "=== attrs"; javap -p -cp "$CP" net.minecraft.world.entity.ai.attributes.Attributes | grep -i camera
echo "=== font"; unzip -l $J | grep -E 'textures/font/|font/include|font/default.json' | head
