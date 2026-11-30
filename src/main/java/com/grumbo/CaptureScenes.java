package com.grumbo;

import com.grumbo.simulation.GPUSimulation;
import com.grumbo.simulation.Planet;
import com.grumbo.simulation.PlanetGenerator;
import com.grumbo.simulation.Render;
import com.grumbo.simulation.Settings;
import com.grumbo.simulation.SimulationSetup;
import com.grumbo.simulation.UnitSet;
import org.joml.Vector3f;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Offline stills and clips.
 * <p>
 * Run from the repo root with Linux LWJGL natives, for example:
 * {@code java -Dgravity.capture=true -Dgravity.capture.frames=72 -cp ... com.grumbo.CaptureScenes regions}
 * The process restores {@code settings.json} when it exits.
 */
public final class CaptureScenes {
    private static final Path SETTINGS = Path.of("src/main/resources/settings/settings.json");

    private CaptureScenes() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("Usage: CaptureScenes regions|merge|collision");
            System.exit(2);
        }
        System.setProperty("gravity.capture", "true");
        byte[] backup = Files.readAllBytes(SETTINGS);
        try {
            switch (args[0]) {
                case "regions" -> regions();
                case "merge" -> pair("merge");
                case "collision" -> pair("collision");
                default -> {
                    System.err.println("Unknown capture: " + args[0]);
                    System.exit(2);
                }
            }
        } finally {
            Files.write(SETTINGS, backup);
            System.out.println("Restored " + SETTINGS.toAbsolutePath());
        }
    }

    /**
     * Galaxy Merger (scaled): five disks, tree-region boxes on.
     * The camera orbits once so the clip shows the partitions in 3D.
     * Frame count is {@code -Dgravity.capture.frames} (default 72, one orbit).
     */
    private static void regions() {
        Settings settings = Settings.getInstance();
        settings.setWidth(1280);
        settings.setHeight(720);

        SimulationSetup setup = new SimulationSetup();
        setup.applyPreset(SimulationSetup.Preset.MERGER_SCALED);
        SimulationSetup.LaunchConfig config = setup.toLaunchConfig();
        System.out.println("Galaxy merger (scaled) bodies=" + config.bodyCount + " bounds=" + config.squareBounds);
        System.out.println(config.suggestedSettings);

        int frames = Integer.getInteger("gravity.capture.frames", 72);
        // Merger default dt is 5e5. Warm-up holds 100, then snaps, and the mid-tree
        // boxes swallow the frame. Stay at 100; the camera orbit is the motion.
        SimulationSetup.SuggestedSettings tuned = new SimulationSetup.SuggestedSettings(
            100f,
            config.suggestedSettings.theta,
            config.suggestedSettings.cameraScale,
            config.suggestedSettings.nodeGlowIntensity,
            10000f,
            "imp"
        );
        GPUSimulation sim = new GPUSimulation(
            config.generator,
            config.squareBounds,
            Render.RenderMode.IMPOSTOR_SPHERES,
            false,
            tuned
        );
        Path out = Path.of("captures", "regions-merger-scaled");
        sim.runCapture(frames, () -> {
            Settings s = Settings.getInstance();
            s.setShowRegions(true);
            // Leaf cubes (depth 0–2) paint over each disk. This band is the mid-tree partitions.
            s.setMinDepth(4);
            s.setMaxDepth(11);
            s.setRenderMode("imp");
            s.setMergingCollisionOrNeither("none");
            s.setFov(50f);
            sim.startRecording(out);
        }, frame -> orbit(frame, frames, 1050f, 1.15f, new Vector3f(0f, 40f, 0f)));
    }

    /**
     * Two equal bodies on a closing trajectory.
     * {@code mode} is {@code merge} or {@code collision}.
     */
    private static void pair(String mode) {
        Settings settings = Settings.getInstance();
        settings.setWidth(1280);
        settings.setHeight(720);

        UnitSet units = UnitSet.SOLAR_SYSTEM_SECOND;
        // mass/density chosen so each body is about 2.5 AU across (see radius()).
        float mass = 1.555e8f;
        float density = 1f;
        float speed = 0.00125f;
        List<Planet> planets = new ArrayList<>();
        planets.add(new Planet(-5f, 0f, 0f, speed, 0f, 0f, mass, density, units));
        planets.add(new Planet(5f, 0f, 0f, -speed, 0f, 0f, mass, density, units));
        // One full workgroup. The init kernel writes every thread's index, so a
        // 2-body buffer is too short. These fillers stay off-camera, inside the box.
        for (int i = 0; i < 254; i++) {
            float x = -80f + (i % 16) * 3f;
            float z = -80f + (i / 16) * 3f;
            planets.add(new Planet(x, -80f, z, 0f, 0f, 0f, 1e-4f, 1f, units));
        }
        System.out.println(mode + " radius AU ≈ " + radiusAu(mass, density) + " bodies " + planets.size());

        GPUSimulation sim = new GPUSimulation(
            new PlanetGenerator(planets, units),
            250f,
            Render.RenderMode.IMPOSTOR_SPHERES,
            false
        );
        Path out = Path.of("captures", "planets-" + mode);
        sim.runCapture(100, () -> {
            Settings s = Settings.getInstance();
            s.setShowRegions(false);
            s.setRenderMode("imp");
            s.setMergingCollisionOrNeither(mode);
            s.setDynamic("static");
            s.setDt(40f);
            s.setElasticity(1.0f);
            s.setCameraScale(10f);
            s.setFov(35f);
            s.setBodyRenderDistance(10000f);
            s.setTheta(0.7f);
            // Stay outside the impostor glow shell (10x body radius) or the solid pass draws nothing.
            lookAt(new Vector3f(0f, 30f, 1100f), new Vector3f(0f, 0f, 0f), new Vector3f(0f, 1f, 0f));
            sim.startRecording(out);
        });
    }

    private static void lookAt(Vector3f eye, Vector3f target, Vector3f up) {
        Settings s = Settings.getInstance();
        s.setCameraPos(new Vector3f(eye));
        s.setCameraFront(new Vector3f(target).sub(eye).normalize());
        s.setCameraUp(new Vector3f(up));
    }

    /**
     * One turn around {@code target}, {@code elevation} radians above the xz plane.
     * Distance is from the target.
     */
    private static void orbit(int frame, int frames, float distance, float elevation, Vector3f target) {
        double ang = 2.0 * Math.PI * frame / Math.max(1, frames);
        float y = target.y + (float) (Math.sin(elevation) * distance);
        float horiz = (float) (Math.cos(elevation) * distance);
        float x = target.x + (float) (Math.sin(ang) * horiz);
        float z = target.z + (float) (Math.cos(ang) * horiz);
        // Fixed world up so the overhead orbit does not roll the disks onto their edge.
        lookAt(new Vector3f(x, y, z), target, new Vector3f(0f, 0f, -1f));
    }

    /** Same radius formula as common.glsl radius(), in simulation length units. */
    private static double radiusAu(float mass, float density) {
        UnitSet units = UnitSet.SOLAR_SYSTEM_SECOND;
        double c = Math.pow(3.0 / (4.0 * Math.PI), 1.0 / 3.0)
            * Math.pow(units.mass() / units.density(), 1.0 / 3.0)
            / units.len();
        return c * Math.pow(mass / density, 1.0 / 3.0);
    }
}
