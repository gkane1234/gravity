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
 * {@code java -Dgravity.capture=true -Dgravity.capture.frames=32 -Dgravity.capture.dt=20000 -cp ... com.grumbo.CaptureScenes regions}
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
     * Galaxy Merger (scaled): five disks, tree-region boxes on, camera fixed.
     * The bodies move, so the boxes change. Frame count is
     * {@code -Dgravity.capture.frames} (default 32). Timestep is
     * {@code -Dgravity.capture.dt} (default 2e4 seconds). One step near the
     * preset's 5e5 flings the inner disk and the boxes fill the frame.
     * {@code -Dgravity.capture.stepsPerFrame} (default 1) repeats that step
     * before each recorded frame. {@code -Dgravity.capture.orbit} (default 0)
     * is a multiple of a circular speed added to every body in a galaxy; the
     * preset itself starts the galaxies at rest.
     * {@code -Dgravity.capture.boundsScale} (default 1) widens the static box.
     * Depth band is
     * {@code minDepth}/{@code maxDepth} (default 4 and 11). Higher values are
     * the large cells. Launch dt is 100 so the 10s warm-up does not arm.
     */
    private static void regions() {
        Settings settings = Settings.getInstance();
        settings.setWidth(1280);
        settings.setHeight(720);

        SimulationSetup setup = new SimulationSetup();
        setup.applyPreset(SimulationSetup.Preset.MERGER_SCALED);
        // 0 keeps the preset, which starts every galaxy at rest.
        // 1 is a circular speed about the barycenter, so the disks travel in the clip.
        float orbit = Float.parseFloat(System.getProperty("gravity.capture.orbit", "0"));
        if (orbit != 0f) {
            applyGalaxyOrbit(setup, orbit);
        }
        SimulationSetup.LaunchConfig config = setup.toLaunchConfig();
        float boundsScale = Float.parseFloat(System.getProperty("gravity.capture.boundsScale", "1"));
        float bounds = config.squareBounds * boundsScale;
        System.out.println("Galaxy merger (scaled) bodies=" + config.bodyCount + " bounds=" + bounds);
        System.out.println(config.suggestedSettings);

        int frames = Integer.getInteger("gravity.capture.frames", 32);
        float dt = Float.parseFloat(System.getProperty("gravity.capture.dt", "20000"));
        // Warm-up arms only when the launch dt is above 100, then overwrites dt
        // after 10s of wall time. Keep the launch value at 100 and set the real step below.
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
            bounds,
            Render.RenderMode.IMPOSTOR_SPHERES,
            false,
            tuned
        );
        Path out = Path.of("captures", "regions-merger-scaled");
        sim.runCapture(frames, () -> {
            Settings s = Settings.getInstance();
            s.setShowRegions(true);
            // Leaf cubes (depth 0–2) paint over each disk. This band is the mid-tree partitions.
            s.setMinDepth(Integer.getInteger("gravity.capture.minDepth", 4));
            s.setMaxDepth(Integer.getInteger("gravity.capture.maxDepth", 11));
            s.setRenderMode("imp");
            s.setMergingCollisionOrNeither("none");
            s.setDynamic(System.getProperty("gravity.capture.bounds", "dynamic"));
            s.setFov(50f);
            s.setDt(dt);
            // Overhead, fixed. The motion in the clip is the simulation.
            // camDist is in camera units (world positions are multiplied by cameraScale 0.2).
            float camDist = Float.parseFloat(System.getProperty("gravity.capture.camDist", "1200"));
            lookAt(
                new Vector3f(0f, 40f + (float) Math.sin(1.15) * camDist, (float) Math.cos(1.15) * camDist),
                new Vector3f(0f, 40f, 0f),
                new Vector3f(0f, 0f, -1f)
            );
            int stepsPerFrame = Integer.getInteger("gravity.capture.stepsPerFrame", 1);
            System.out.println("capture dt=" + s.getDt()
                + " stepsPerFrame=" + stepsPerFrame
                + " orbit=" + orbit
                + " regionAlpha=" + System.getProperty("gravity.capture.regionAlpha", "0.1"));
            sim.startRecording(out);
        });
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

    /**
     * Gives each galaxy one shared velocity so the whole disk moves together.
     * Direction is tangential in the XZ plane (the view from above). The
     * mass-weighted mean is removed so the group stays in frame.
     * {@code factor} is a multiple of the circular speed about the barycenter.
     */
    private static void applyGalaxyOrbit(SimulationSetup setup, float factor) {
        List<SimulationSetup.SceneItem> items = setup.getItems();
        int n = items.size();
        double[] mass = new double[n];
        double cx = 0, cy = 0, cz = 0, total = 0;
        for (int i = 0; i < n; i++) {
            SimulationSetup.SceneItem item = items.get(i);
            // Particle masses span 0.2x to 2x the item mass. The center dominates.
            mass[i] = item.centerMass + item.bodyCount * item.mass * 1.1;
            total += mass[i];
            cx += mass[i] * item.cx;
            cy += mass[i] * item.cy;
            cz += mass[i] * item.cz;
        }
        cx /= total;
        cy /= total;
        cz /= total;
        double g = setup.getUnitSet().gravitationalConstant();
        double[] vx = new double[n];
        double[] vy = new double[n];
        double[] vz = new double[n];
        double mvx = 0, mvy = 0, mvz = 0;
        for (int i = 0; i < n; i++) {
            SimulationSetup.SceneItem item = items.get(i);
            double rx = item.cx - cx;
            double ry = item.cy - cy;
            double rz = item.cz - cz;
            double r = Math.sqrt(rx * rx + ry * ry + rz * rz);
            if (r < 1e-3) {
                continue;
            }
            // Cross with +Y. Overhead camera looks down Y, so this motion is across the frame.
            double tx = -rz;
            double tz = rx;
            double horiz = Math.sqrt(tx * tx + tz * tz);
            if (horiz < 1e-3) {
                tx = 0;
                tz = 1;
                horiz = 1;
            }
            double speed = factor * Math.sqrt(g * total / r);
            vx[i] = tx / horiz * speed;
            vz[i] = tz / horiz * speed;
            mvx += mass[i] * vx[i];
            mvy += mass[i] * vy[i];
            mvz += mass[i] * vz[i];
        }
        mvx /= total;
        mvy /= total;
        mvz /= total;
        for (int i = 0; i < n; i++) {
            items.get(i).bulkVx = (float) (vx[i] - mvx);
            items.get(i).bulkVy = (float) (vy[i] - mvy);
            items.get(i).bulkVz = (float) (vz[i] - mvz);
            System.out.println("orbit " + items.get(i).label
                + " v=(" + items.get(i).bulkVx + "," + items.get(i).bulkVy + "," + items.get(i).bulkVz + ")");
        }
    }

    private static void lookAt(Vector3f eye, Vector3f target, Vector3f up) {
        Settings s = Settings.getInstance();
        s.setCameraPos(new Vector3f(eye));
        s.setCameraFront(new Vector3f(target).sub(eye).normalize());
        s.setCameraUp(new Vector3f(up));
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
