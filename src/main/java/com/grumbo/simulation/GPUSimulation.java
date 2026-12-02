package com.grumbo.simulation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.io.BufferedWriter;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import com.grumbo.debug.Debug;
import com.grumbo.record.Recording;
import com.grumbo.gpu.SSBO;
import com.grumbo.gpu.GPUCommands;
import static org.lwjgl.opengl.GL43.*;
import com.grumbo.gpu.GPU;
/**
 * GPUSimulation class for the GPU simulation.
 * Runs the simulation loop and manages the simulation state.
 * Manages the command queue and processes commands.
 * @author Grumbo
 * @version 1.0
 * @since 1.0
 */
public class GPUSimulation {
    
    private BarnesHut barnesHut;
    private Render render;
    private OpenGLWindow openGlWindow;
    private final ConcurrentLinkedQueue<GPUCommands.GPUCommand> commandQueue = new ConcurrentLinkedQueue<>();
    private PlanetGenerator planetGenerator;
    private UnitSet units;
    
    /**
     * State of the simulation.
     * LOADING: The simulation is loading.
     * RUNNING: The simulation is running.
     * PAUSED: The simulation is paused.
     * FRAME_ADVANCE: The simulation is advancing one frame.
     * STOPPED: The simulation is stopped.
     */
    public enum State {
        LOADING,
        RUNNING,
        PAUSED,
        FRAME_ADVANCE,
        STOPPED
    }

    public State state = State.PAUSED;
    @SuppressWarnings("unused")
    private boolean debug;
    private final SimulationSetup.SuggestedSettings launchSettings;
    private boolean cleanedUp = false;

    private static final float DT_WARMUP_VALUE = 100f;
    private static final float DT_WARMUP_SECONDS = 10f;
    private Float dtWarmUpTarget = null;
    private long dtWarmUpEndNanos = 0L;

    // Recording
    private Recording recording;
    private boolean isRecording = false;
    private int recordFrameIndex = 0;
    private int initialbodiesContained = 0;
    private Path recordDir;
    private Path recordDirOverride;
    private BufferedWriter recordMetaWriter;

    private int currentBodies = 0;
    private int merged = 0;
    private int outOfBounds = 0;
    /**
     * Constructor for the GPUSimulation class.
     * Used to create a simulation with specific settings.
     */
    public static GPUSimulation createSolarSystemSimulation() {


        PlanetGenerator planetGenerator = PlanetGenerator.makeSolarSystem();
        planetGenerator.changeUnitSet(UnitSet.SOLAR_SYSTEM_HOUR);
        float boundSize = 10;
        float[][] bounds = new float[][] {{-boundSize, -boundSize, -boundSize}, {boundSize, boundSize, boundSize}};
        System.out.println("Planet generator num planets: " + planetGenerator.getNumPlanets());


        Render.RenderMode renderMode = Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW;


        return new GPUSimulation(planetGenerator, bounds, renderMode, true);

    }

    public static GPUSimulation createJumboSimulation() {
        ArrayList<Planet> planets = new ArrayList<>();
        Planet jumbo = new Planet(0,0,0,0,0,0,100000f,10);
        Planet jumbo2 = new Planet(0,0,-1000,0,0,0,100000f,1);
        planets.add(jumbo);
        planets.add(jumbo2);
        return new GPUSimulation(new PlanetGenerator(planets), 10, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, true);
    }

    public static GPUSimulation createSeveralDisksSimulation() {
        int numDisks = 10;
        int[] numPlanetsRange = {100000, 500000};
        float[] radiusRangeLow = {100, 100};
        float[] stellarDensityRange = {0.05f, 0.1f};
        float[] mRange = {1, 12};
        float[] densityRange = {1f, 1f};
        float[] centerX = {0, 1};
        float[] centerY = {0, 1};
        float[] centerZ = {0, 1};
        float[] relativeVelocityX = {-1, 1};
        float[] relativeVelocityY = {-1, 1};
        float[] relativeVelocityZ = {-1, 1};
        float[] phiRange = {0, (float)Math.PI};
        float[] centerMassRange = {1, 1};
        float[] centerDensityRange = {10f, 10f};
        float[] adherenceToPlaneRange = {0.8f,1f};
        float orbitalFactor = 1f;
        boolean giveOrbitalVelocity = true;
        return new GPUSimulation(PlanetGenerator.createSeveralDisks(numDisks, numPlanetsRange, radiusRangeLow, stellarDensityRange, mRange, densityRange, centerX, centerY, centerZ, relativeVelocityX, relativeVelocityY, relativeVelocityZ, phiRange, centerMassRange, centerDensityRange, adherenceToPlaneRange, orbitalFactor, giveOrbitalVelocity, UnitSet.SOLAR_SYSTEM_SECOND), 10, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, true);
    }

    public static GPUSimulation createSeveralDisksAroundAnotherDiskSimulation() {

        int numDisks = 13;
        float squareVelocity = 0.001f;
        float squareCenter = 3000;
        int[] numPlanetsRange = {250_000,250_000};
        float[] radiusRangeLow = {1, 2};
        float[] stellarDensityRange = {100,100};
        float[] mRange = {0.1f, 3f};
        float[] densityRange = {1f, 1f};
        float[] centerX = {-squareCenter, squareCenter};
        float[] centerY = {-squareCenter, squareCenter};
        float[] centerZ = {-squareCenter, squareCenter};
        float[] relativeVelocityX = {-squareVelocity, squareVelocity};
        float[] relativeVelocityY = {-squareVelocity, squareVelocity};
        float[] relativeVelocityZ = {-squareVelocity, squareVelocity};
        float[] phiRange = {0, (float)Math.PI};
        float[] centerMassRange = {1000000,1000000};
        float[] centerDensityRange = {0.9f,1f};
        float[] adherenceToPlaneRange = {0.97f,1f};
        float orbitalFactor = 1f;
        boolean giveOrbitalVelocity = true;


        int centerDiskPlanets = 600_000;
        float[] centerDiskRadius = {2,1000};
        float[] centerDiskLocation = {(centerX[0]+centerX[1])/2, (centerY[0]+centerY[1])/2, (centerZ[0]+centerZ[1])/2};
        float[] centerDiskRelativeVelocity = {0, 0, 0};
        float centerDiskPhi = (float)(Math.PI/2);
        float centerDiskCenterMass = 200000f;
        float centerDiskCenterDensity = 0.9f;
        float centerDiskAdherenceToPlane = 0.995f;
        float centerDiskOrbitalFactor = 1f;
        boolean centerDiskGiveOrbitalVelocity = true;

        PlanetGenerator pg = PlanetGenerator.makeNewRandomDisk(centerDiskPlanets, centerDiskRadius, mRange, densityRange, centerDiskLocation, centerDiskRelativeVelocity, centerDiskPhi, centerDiskCenterMass, centerDiskCenterDensity, centerDiskAdherenceToPlane, centerDiskOrbitalFactor, false,centerDiskGiveOrbitalVelocity, UnitSet.SOLAR_SYSTEM_SECOND);
        pg= new PlanetGenerator(pg, PlanetGenerator.createSeveralDisks(numDisks, numPlanetsRange, radiusRangeLow, stellarDensityRange, mRange, densityRange, centerX, centerY, centerZ, relativeVelocityX, relativeVelocityY, relativeVelocityZ, phiRange, centerMassRange, centerDensityRange, adherenceToPlaneRange, orbitalFactor, giveOrbitalVelocity, UnitSet.SOLAR_SYSTEM_SECOND));
        
        return new GPUSimulation(pg, centerX[1]*2/100, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, true);
    }
    



    public static GPUSimulation createDiskSimulation() {
        PlanetGenerator pg = new PlanetGenerator();
        float[] radius = {100, 100000};
        float[] mRange = {10, 120};
        float[] densityRange = {0.1f, 0.1f};
        //Planet center = new Planet(1,0,0,0,0,0,100000);
        //planets.addAll(Planet.makeNewRandomDisk(1_000_000, radius, mRange, (float)(java.lang.Math.PI/2), true, true, center));
        pg.add(PlanetGenerator.makeNewRandomDisk(1_000_00, radius, mRange, densityRange, 
                    new float[] {0,0,0}, new float[] {0.1f,0,0},(float)(-java.lang.Math.PI*Math.random()),
                     100000000f,100f,
                     0.98f,1f,false, true, UnitSet.SOLAR_SYSTEM_SECOND));
        pg.add(PlanetGenerator.makeNewRandomDisk(1_000_00, radius, mRange, densityRange, 
                    new float[] {0,100000,0}, new float[] {0,0.1f,0},(float)(java.lang.Math.PI*Math.random()), 
                    100000000f,100f,
                    0.98f,1f,false, true, UnitSet.SOLAR_SYSTEM_SECOND));
        pg.add(PlanetGenerator.makeNewRandomDisk(1_000_00, radius, mRange, densityRange, 
        new float[] {0,-100000,0}, new float[] {0.1f,-1f,0},(float)(-java.lang.Math.PI*Math.random()),
            100000000f,100f,
            0.98f,1f,false, true, UnitSet.SOLAR_SYSTEM_SECOND));
        pg.add(PlanetGenerator.makeNewRandomDisk(1_000_00, radius, mRange, densityRange, 
                    new float[] {0,100000,100000}, new float[] {0,0.1f,-0.3f},(float)(java.lang.Math.PI*Math.random()), 
                    100000000f,100f,
                    0.98f,1f,false, true, UnitSet.SOLAR_SYSTEM_SECOND));
        return new GPUSimulation(pg, 1_000_000, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, true);
    }

    public static GPUSimulation createBoxSimulation() {
        PlanetGenerator pg = new PlanetGenerator();
        float[] xRange = {-40000, 40000};
        float[] yRange = {-40000, 40000};
        float[] zRange = {-40000, 40000};
        float[] xVRange = {-0, 0};
        float[] yVRange = {-0, 0};
        float[] zVRange = {-0, 0};
        float[] mRange = {10, 10000};
        float[] densityRange = {1, 1};
        Planet center = new Planet(0, 0, 0, 0, 0, 0, 10000);
        //Planet center2 = new Planet(100,0,0,0,0,0,10);
        pg.add(PlanetGenerator.makeNewRandomBox(30, xRange, yRange, zRange, xVRange, yVRange, zVRange, mRange, densityRange));
        pg.add(center);
        //planets.add(center2);

        return new GPUSimulation(pg, 80000, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, true);
    }

    public static GPUSimulation collisionTest() {
        ArrayList<Planet> newPlanets = new ArrayList<>();
        UnitSet units = UnitSet.SOLAR_SYSTEM_SECOND;
        int numAlive = 5_000_000;
        for (int i = 0; i < numAlive; i++) {
            newPlanets.add(new Planet((float)(1*java.lang.Math.random()), (float)(1*java.lang.Math.random()), (float)(1*java.lang.Math.random()), 0, 0, 0, 1f));
        }

        Collections.shuffle(newPlanets);
        return new GPUSimulation(new PlanetGenerator(newPlanets, units), 10, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, true);
    }

    public static GPUSimulation twoPlanets() {
        ArrayList<Planet> newPlanets = new ArrayList<>();
        newPlanets.add(new Planet(0, 0, 0, 0, 0, 0, 100));
        newPlanets.add(new Planet(20, 0, 0, 0, 0, 0, 100));
        newPlanets.add(new Planet(-20, 0, 0, 0, 0, 0, 100));
        return new GPUSimulation(new PlanetGenerator(newPlanets), 10, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, true);
    }

    public GPUSimulation(PlanetGenerator planetGenerator, float squareBounds, Render.RenderMode renderMode, boolean debug) {
        this(planetGenerator, squareBounds, renderMode, debug, null);
    }

    public GPUSimulation(PlanetGenerator planetGenerator, float squareBounds, Render.RenderMode renderMode,
                         boolean debug, SimulationSetup.SuggestedSettings launchSettings) {
        this(planetGenerator,
            new float[][] {{-squareBounds, -squareBounds, -squareBounds}, {squareBounds, squareBounds, squareBounds}},
            renderMode, debug, launchSettings);
    }

    public GPUSimulation(PlanetGenerator planetGenerator, float[][] bounds, Render.RenderMode renderMode, boolean debug) {
        this(planetGenerator, bounds, renderMode, debug, null);
    }

    public GPUSimulation(PlanetGenerator planetGenerator, float[][] bounds, Render.RenderMode renderMode,
                         boolean debug, SimulationSetup.SuggestedSettings launchSettings) {

        this.planetGenerator = planetGenerator;
        this.initialbodiesContained = planetGenerator.getNumPlanets();
        this.openGlWindow = new OpenGLWindow(this);
        this.barnesHut = new BarnesHut(this, debug, bounds);
        this.render = new Render(this, renderMode, debug);
        this.debug = debug;
        this.launchSettings = launchSettings;

        Debug.setDebugsSelected(new String[] {
            "ComputeShaderCode",
            //"COMPUTE_INIT",
            // "COMPUTE_MORTON_ENCODE",
            //"COMPUTE_DEAD_COUNT",
            //"COMPUTE_DEAD_EXCLUSIVE_SCAN",
            // "COMPUTE_DEAD_SCATTER",
            //"COMPUTE_RADIX_HIST",
            //"COMPUTE_RADIX_PARALLEL_SCAN",
            //"COMPUTE_RADIX_EXCLUSIVE_SCAN",
            //"COMPUTE_RADIX_SCATTER",
            //"COMPUTE_BUILD_BINARY_RADIX_TREE",
            //"COMPUTE_INIT_LEAVES",
            //"COMPUTE_RESET",
            //"COMPUTE_PROPAGATE_NODES",
            // "COMPUTE_FORCE_COMPUTE",
            //"COMPUTE_MERGE",
            //"COMPUTE_DEBUG",
        });
    }

    public GPUSimulation(PlanetGenerator planetGenerator, float squareBounds, boolean debug) {
        this(planetGenerator, squareBounds, Render.RenderMode.IMPOSTOR_SPHERES_WITH_GLOW, debug);
    }

    public GPUSimulation(PlanetGenerator planetGenerator) {
        this(planetGenerator, 10, true);
    }

    /**
     * Constructor for the GPUSimulation class.
     * Used to create a simulation with specific settings.
     * @param planets the planets to add to the simulation
     * @param renderMode the render mode
     * @param debug whether to debug the simulation
     */
    public GPUSimulation(ArrayList<Planet> planets, Render.RenderMode renderMode, boolean debug) {
        this(new PlanetGenerator(planets), 10, renderMode, debug);
    }


    


    private void init() {
        openGlWindow.init();
        if (launchSettings != null) {
            launchSettings.apply(Settings.getInstance());
            startDtWarmUpIfNeeded(launchSettings.dt);
            Settings.getInstance().saveSettings();
            System.out.println("Launch settings applied: " + launchSettings);
        }
        GPU.initGPU(this);
        barnesHut.init();
        render.init();
    }

    private void startDtWarmUpIfNeeded(float configuredDt) {
        if (configuredDt <= DT_WARMUP_VALUE) {
            return;
        }
        dtWarmUpTarget = configuredDt;
        dtWarmUpEndNanos = System.nanoTime() + (long) (DT_WARMUP_SECONDS * 1_000_000_000L);
        Settings.getInstance().setDt(DT_WARMUP_VALUE);
        System.out.println("dt warm-up: " + DT_WARMUP_VALUE + " for " + (int) DT_WARMUP_SECONDS
            + "s, then " + configuredDt);
    }

    private void tickDtWarmUp() {
        if (dtWarmUpTarget == null || System.nanoTime() < dtWarmUpEndNanos) {
            return;
        }
        Settings.getInstance().setDt(dtWarmUpTarget);
        System.out.println("dt warm-up complete: dt=" + dtWarmUpTarget);
        dtWarmUpTarget = null;
        dtWarmUpEndNanos = 0L;
    }

    /**
     * Check for OpenGL errors.
     * Note: if this is not run after each operation sent to the GPU, an error could have occured on ANY of the previous operations since it was last run.
     * @param operation the name of the operation that was just performed on the GPU.
     */
    public static void checkGLError(String operation) {
        int error = glGetError();
        if (error != GL_NO_ERROR) {
            System.err.println("OpenGL Error " + operation + ": " + error);
        }
    }

    private int frame = 0;
    /**
     * Runs the simulation loop, this is the main loop of the simulation.
     */
    public void run() {
        init();
        System.out.println("Debugs connected:");
        Debug.outputAllConnectedDebugs();
        
        while (state != State.STOPPED) {
            step();
            openGlWindow.step();
            checkGLError("after openGlWindow.step");
            Debug.addDebugToFile(frame);
            frame++;
        }
        cleanup();
    }

    /**
     * Runs {@code frames} simulated frames and then stops.
     * {@code beforeLoop} runs after GPU init, so it can override launch settings
     * and start recording before the first step.
     */
    public void runCapture(int frames, Runnable beforeLoop) {
        runCapture(frames, beforeLoop, null);
    }

    /**
     * Same as {@link #runCapture(int, Runnable)}. {@code eachFrame} runs at the
     * start of each frame, before the step, and receives the zero-based frame index.
     */
    public void runCapture(int frames, Runnable beforeLoop, java.util.function.IntConsumer eachFrame) {
        init();
        if (beforeLoop != null) {
            beforeLoop.run();
        }
        state = State.RUNNING;
        long started = System.nanoTime();
        while (state != State.STOPPED) {
            if (eachFrame != null) {
                eachFrame.accept(frame);
            }
            step();
            openGlWindow.step();
            checkGLError("after openGlWindow.step");
            frame++;
            double sec = (System.nanoTime() - started) / 1_000_000_000.0;
            System.out.println("capture frame " + frame + "/" + frames + " (" + String.format("%.2f", sec) + "s)");
            if (frame >= frames) {
                stop();
            }
        }
        cleanup();
    }

    /**
     * Steps the simulation if the state is RUNNING, or FRAME_ADVANCE, and renders the simulation.
     */
    public void step() {
        checkGLError("before step");
        tickDtWarmUp();
        processCommands();
        checkGLError("after processCommands");
        if (state == State.RUNNING) {
            // Capture only. Each recorded frame can integrate several stable steps
            // so the galaxies travel without one step exceeding an inner orbit.
            int stepsPerFrame = Integer.getInteger("gravity.capture.stepsPerFrame", 1);
            for (int extra = 1; extra < stepsPerFrame; extra++) {
                barnesHut.step();
            }
            barnesHut.step();
            checkGLError("after barnesHut.step");
            
            render.render(state);
            checkGLError("after render");
            captureIfRecording();
        }

        if (state == State.PAUSED) {

            
            render.render(state);
            checkGLError("after render");
        }

        if (state == State.FRAME_ADVANCE) {
            checkGLError("after barnesHut.step");
            barnesHut.step();
            render.render(state);
            checkGLError("after render");
            captureIfRecording();
            state = State.PAUSED;
        }
    }
    /**
     * Captures the frame if recording is enabled.
     */
    private void captureIfRecording() {
        if (!isRecording || recording == null || !recording.isRunning()) return;
        recording.capture(recordFrameIndex);
        if (recordMetaWriter != null) {
            try {
                recordMetaWriter.write("frame " + recordFrameIndex);
                recordMetaWriter.newLine();
                recordMetaWriter.flush();
            } catch (IOException e) {
                System.err.println("Failed writing recording metadata: " + e.getMessage());
            }
        }
        recordFrameIndex++;
    }
    
    /**
     * Processes the commands in the command queue.
     */
    public void processCommands() {
        GPUCommands.GPUCommand cmd;
        while ((cmd = commandQueue.poll()) != null) {
            cmd.run(this);
        }
    }
 
    /* --------- Helper functions --------- */

    /**
     * Gets the unit set.
     * @return the unit set.
     */
    public UnitSet getUnitSet() {
        return planetGenerator.getUnitSet();
    }




        
    /**
     * Enqueues a command into the command queue.
     * @param command the command to enqueue.
     */
    public void enqueue(GPUCommands.GPUCommand command) {
        if (command != null) {
            commandQueue.offer(command);
        }
    }

    /**
     * Gets the number of bodies in the simulation.
     * @return the number of bodies in the simulation.
     */
    public int initialNumBodies() {
        return planetGenerator.getNumPlanets();
    }



    /**
     * Updates the current number of bodies in the simulation by reading the values from the SSBO on the GPU.
     * Note: this is EXTREMELY slow.
     */
    public void updateCurrentBodies() { //Note: this is EXTREMELY slow.

        if (barnesHut == null || GPU.SSBO_SIMULATION_VALUES == null) {
            currentBodies = initialNumBodies();

            return;
        }
        SSBO valuesSSBO = GPU.SSBO_SIMULATION_VALUES;
        valuesSSBO.refreshCache();
        Object[][] header = valuesSSBO.getData(new String[] {
            "numBodies",
            "outOfBounds"
        });

        System.out.println("Header: " + Arrays.toString(header));

        currentBodies = (Integer)header[0][0];
        outOfBounds = (Integer)header[2][0];

    }

    /**
     * Gets the bounds of the simulation.
     * @return the bounds of the simulation.
     */
    public float[][] getBounds() {
        return barnesHut.getBounds();
    }

    /**
     * Gets the bounded barnes hut.
     * @return the bounded barnes hut.
     */
    public BarnesHut getBarnesHut() {
        return barnesHut;
    }

    /**
     * Gets the render.
     * @return the render.
     */
    public Render getRender() {
        return render;
    }


    /**
     * Gets the current number of bodies in the simulation.
     * @return the current number of bodies in the simulation.
     */
    public int currentBodies() { 
        return currentBodies;
    }

    /**
     * Gets the number of bodies that have been merged in the simulation.
     * @return the number of bodies that have been merged in the simulation.
     */
    public int merged() {
        return merged;
    }

    /**
     * Gets the number of bodies that have been lost to out of bounds in the simulation.
     * @return the number of bodies that have been lost to out of bounds in the simulation.
     */
    public int outOfBounds() {
        return outOfBounds;
    }

    /**
     * Gets the internal nodes SSBO for the Barnes Hut tree.
     * Used for regions rendering.
     * @return the internal nodes SSBO for the Barnes Hut tree.
     */
    public com.grumbo.gpu.SSBO barnesHutNodesSSBO() {
        return GPU.SSBO_INTERNAL_NODES;
    }

    /**
     * Gets the values SSBO for the simulation.
     * @return the values SSBO for the simulation.
     */
    public com.grumbo.gpu.SSBO barnesHutValuesSSBO() {
        return GPU.SSBO_SIMULATION_VALUES;
    }

    /**
     * Uploads the planet data to the GPU.
     * @param planetGenerator the planet generator.
     */
    // public void uploadPlanetsData(PlanetGenerator planetGenerator) {
    //     barnesHut.uploadPlanetsData(planetGenerator);
    // }


    /**
     * Gets the performance text for the simulation.
     * @return the performance text for the simulation.
     */
    public String getPerformanceText() {
        return barnesHut.debugString;
    }

    /**
     * Gets the number of steps in the simulation.
     * @return the number of steps in the simulation.
     */
    public int getSteps() {
        return barnesHut.getSteps();
    }

    /**
     * Gets the planet generator.
     * @return the planet generator.
     */
    public PlanetGenerator getPlanetGenerator() {
        return planetGenerator;
    }

    /**
     * Toggles the regions rendering.
     */
    public void toggleRegions() {
        Settings.getInstance().setShowRegions(!Settings.getInstance().isShowRegions());
    }

    /**
     * Toggles the crosshair rendering.
     */
    public void toggleCrosshair() {
        openGlWindow.setShowCrosshair(!openGlWindow.getShowCrosshair());
    }

    /**
     * Pauses the simulation.
     */
    public void pause() {
        state = State.PAUSED;
    }

    /**
     * Resumes the simulation.
     */
    public void resume() {
        state = State.RUNNING;
    }

    /**
     * Stops the simulation.
     */
    public void stop() {
        state = State.STOPPED;
    }

    /**
     * Advances the simulation by one frame.
     */
    public void frameAdvance() {
        state = State.FRAME_ADVANCE;
    }
    
    /* --------- Cleanup --------- */
    /**
     * Cleans up the simulation.
     */
    public void cleanup() {
        if (cleanedUp) {
            return;
        }
        cleanedUp = true;

        GPU.cleanup();
        if (isRecording) {
            stopRecording();
        }
    }

    // public ArrayList<Planet> getPlanets() {
    //     return planets;
    // }

    /* --------- Recording control --------- */
    /**
     * Toggles the recording.
     */
    public void toggleRecording() {
        if (isRecording) {
            stopRecording();
        } else {
            startRecording();
        }
    }

    /**
     * Starts recording PNG frames into {@code directory}.
     */
    public void startRecording(Path directory) {
        recordDirOverride = directory;
        startRecording();
    }

    /**
     * Starts the recording.
     */
    private void startRecording() {
        try {
            if (recordDirOverride != null) {
                recordDir = recordDirOverride;
            } else {
                String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
                recordDir = Path.of("captures", "rec_" + ts);
            }
            Files.createDirectories(recordDir);
            int width = Settings.getInstance().getWidth();
            int height = Settings.getInstance().getHeight();
            recording = new Recording();
            recording.start(recordDir, width, height, true, "frame", false, true, 2);
            recordFrameIndex = 0;
            Path meta = recordDir.resolve("metadata.txt");
            recordMetaWriter = Files.newBufferedWriter(meta, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            recordMetaWriter.write("bodies " + initialbodiesContained);
            recordMetaWriter.newLine();
            recordMetaWriter.write("frames");
            recordMetaWriter.newLine();
            recordMetaWriter.flush();
            isRecording = true;
            System.out.println("Recording started: " + recordDir.toAbsolutePath());
        } catch (IOException e) {
            System.err.println("Failed to start recording: " + e.getMessage());
        }
    }

    /**
     * Stops the recording.
     */
    private void stopRecording() {
        isRecording = false;
        if (recording != null && recording.isRunning()) {
            recording.stop();
        }
        if (recordMetaWriter != null) {
            try { recordMetaWriter.flush(); recordMetaWriter.close(); } catch (IOException ignored) {}
            recordMetaWriter = null;
        }
        System.out.println("Recording stopped.");
    }

}