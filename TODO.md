# Gravity work list

Shots for the first three items are in `docs/gallery/`.

## Now

1. Picture of the Barnes-Hut regions on the Small Galaxy preset.
   `docs/gallery/regions-small-galaxy.png`
   Region boxes are the mid-tree band (node depth 4–11). Depth 0–2 is one cube per star and covers the disk.
2. Short clip of two planets merging.
   `docs/gallery/planets-merging.mp4` (100 frames, 30 fps)
3. Short clip of two planets colliding and bouncing apart.
   `docs/gallery/planets-colliding.mp4` (100 frames, 30 fps)

Regenerate from the repo root:

```
mvn -Dlwjgl.natives=natives-linux -DskipTests compile
mvn -Dlwjgl.natives=natives-linux -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt
java -Dgravity.capture=true -cp "target/classes:$(cat target/cp.txt)" com.grumbo.CaptureScenes regions
java -Dgravity.capture=true -cp "target/classes:$(cat target/cp.txt)" com.grumbo.CaptureScenes merge
java -Dgravity.capture=true -cp "target/classes:$(cat target/cp.txt)" com.grumbo.CaptureScenes collision
```

`CaptureScenes` writes PNG frames under `captures/` and restores `src/main/resources/settings/settings.json` on exit. On Linux, software OpenGL 4.5 is enough (`LIBGL_ALWAYS_SOFTWARE=1`).

## Already tracked

Bugs and the longer feature list stay in `ISSUES.md` and the README. This file is only the queue started here.
