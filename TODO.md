# Gravity work list

The regions clip is on the landing page. The planet clips are in `docs/gallery/`.

## Now

1. Video of the Barnes-Hut regions on the Galaxy Merger (scaled) preset, on the landing page after the frame description.
   `website/videos/regions-merger.mp4` (32 frames, 10 fps). Timestep is 2e4 seconds so the disks and boxes move.
   The merger preset's 5e5 step flings the inner stars and the boxes cover the frame.
   Region boxes are the mid-tree band (node depth 4–11). Depth 0–2 is one cube per star and covers each disk.
   The earlier Small Galaxy still is `docs/gallery/regions-small-galaxy.png`.
2. Short clip of two planets merging.
   `docs/gallery/planets-merging.mp4` (100 frames, 30 fps)
3. Short clip of two planets colliding and bouncing apart.
   `docs/gallery/planets-colliding.mp4` (100 frames, 30 fps)

Regenerate from the repo root:

```
mvn -Dlwjgl.natives=natives-linux -DskipTests compile
mvn -Dlwjgl.natives=natives-linux -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt
java -Dgravity.capture=true -cp "target/classes:$(cat target/cp.txt)" com.grumbo.CaptureScenes regions
# Frame names include a timestamp. Sort them into a 24 fps sequence:
stage=$(mktemp -d)
i=0
for f in $(find captures/regions-merger-scaled -name 'frame_*.png' | sort); do
  ln -s "$PWD/$f" "$(printf '%s/frame_%06d.png' "$stage" "$i")"
  i=$((i+1))
done
ffmpeg -y -framerate 10 -i "$stage/frame_%06d.png" -c:v libx264 -pix_fmt yuv420p -crf 18 -movflags +faststart website/videos/regions-merger.mp4
rm -rf "$stage"
java -Dgravity.capture=true -cp "target/classes:$(cat target/cp.txt)" com.grumbo.CaptureScenes merge
java -Dgravity.capture=true -cp "target/classes:$(cat target/cp.txt)" com.grumbo.CaptureScenes collision
```

`CaptureScenes` writes PNG frames under `captures/` and restores `src/main/resources/settings/settings.json` on exit. On Linux, software OpenGL 4.5 is enough (`LIBGL_ALWAYS_SOFTWARE=1`).

## Already tracked

Bugs and the longer feature list stay in `ISSUES.md` and the README. This file is only the queue started here.
