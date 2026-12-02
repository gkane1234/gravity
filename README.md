# GravityChunk — GPU Barnes–Hut N-Body Simulator

[![CI](https://github.com/gkane1234/gravity/actions/workflows/ci.yml/badge.svg)](https://github.com/gkane1234/gravity/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

**GravityChunk** is a GPU-only Barnes–Hut N-body gravitational simulator built with **18 hand-written GLSL compute shaders** (OpenGL 4.6 / GLSL 4.30) and a **Java / LWJGL** host engine. Every per-frame step—dead-slot compaction, dynamic bounding-box reduction, 63-bit Morton encoding, 4-pass GPU radix sort, Karras binary radix tree construction, bottom-up center-of-mass propagation, tree force traversal, and collisions/merges—executes directly on the GPU without CUDA.

**Project overview & video demos:** [gravity-website-alpha.vercel.app](https://gravity-website-alpha.vercel.app)

![GravityChunk galaxy disk simulation running at 141 FPS](website/videos/poster.jpg)

---

## Performance & Capabilities

- **140+ FPS** on multi-million-body galaxy disk & merger demos (3.85M-body *Merger, full* preset included).
- Scales to **tens of millions of bodies (~10 FPS)** via $O(N \log N)$ GPU Barnes–Hut tree approximation and chunked streaming initialization.
- **No CUDA required:** Pure OpenGL 4.6 / GLSL 4.30 compute shaders (`GL_ARB_gpu_shader_int64` / `GL_NV_gpu_shader5`).
- **Custom NASA JPL SPICE `.bsp` parser:** From-scratch Java DAF/SPK binary reader (`SpiceKernel.java`) evaluating Type 2, Type 3, and Type 9 (degree 1) ephemeris segments with unit tests (`SpiceKernelTest.java`).
- **Custom immediate-mode OpenGL/GLFW UI:** Setup screen and live in-simulation settings overlay (`com.grumbo.ui`) with real-time parameter editing (opening angle $\theta$, softening, timestep, collision/merge mode, visual glow).

---

## Per-Frame GPU Compute Pipeline

All compute kernels are orchestrated through `src/main/resources/shaders/compute/bh_main.comp` with shared SSBO layouts in `common/common.glsl`:

1. **Reset & Dead Compaction (`bh_update.comp`, `bh_dead.comp`):** Two-bucket GPU radix compaction moves out-of-bounds or merged empty slots to the tail of the flat node buffer.
2. **Dynamic AABB & 63-Bit Morton Encoding (`bh_morton.comp`):** Rebuilds the bounding box from inlier bodies (5% inlier margin, 10% per-step growth cap), quantizes each axis into $2^{21}$ bins, and interleaves bits into a 63-bit spatial key.
3. **4-Bit GPU Radix Sort (`bh_radix.comp`):** Sorts 63-bit Morton keys 4 bits per pass (16 buckets) using per-workgroup histograms, inclusive scans, global bucket offsets, and scatter passes.
4. **Karras (2012) Binary Radix Tree (`bh_tree.comp`):** Constructs the binary hierarchy in parallel, initializes leaves, and runs 64 bottom-up propagation passes (halving dispatch sizes down to a 4-workgroup floor) to compute node mass, center of mass, luminosity-weighted color, and bounding boxes.
5. **Barnes–Hut Force Traversal & Integration (`bh_force.comp`):** Each body walks the tree from the root using an explicit 64-entry stack. Internal nodes are approximated as a single mass when:
   $$\frac{\text{halfLongestSide}}{\text{distance}} < \theta$$
   Overlapping leaves either apply elastic impulses with penetration correction (`COLLISION`) or enqueue parallel merge tasks (`MERGING`).
6. **Parallel Merging (`bh_merge.comp`):** Resolves queued merges with atomic locks on involved bodies, conserving mass and linear momentum.

---

## Controls

| Input | Action |
| --- | --- |
| `W` `A` `S` `D` / `Space` / `Shift` | Move camera |
| Mouse drag | Orbit / look around |
| Scroll wheel | Adjust camera speed / zoom |
| `P` | Pause / resume simulation |
| `F6` | Toggle PNG frame capture (`captures/`) |
| `Esc` | Open / close live settings overlay |

---

## Build & Run

### Prerequisites
- **JDK 17+** and **Maven 3.8+**
- 64-bit GPU with **OpenGL 4.6 compatibility profile** and 64-bit GLSL integer support (`GL_ARB_gpu_shader_int64` or `GL_NV_gpu_shader5`)

### Commands
```bash
# Run unit tests (SPICE binary kernel parser)
mvn test

# Run directly with Maven (OS-appropriate LWJGL natives selected automatically)
mvn compile exec:java

# Build a runnable shaded JAR
mvn -DskipTests package
java -Xmx8g -jar target/gravitychunk-1.0-SNAPSHOT.jar
```

---

## Repository Layout

```text
gravity/
├── src/main/java/com/grumbo/
│   ├── simulation/     # Frame dispatch, renderer, chunked PlanetGenerator, UnitSet, SpiceKernel
│   ├── gpu/            # ComputeProgram, SSBO, Uniform, GPU resource manager
│   ├── ui/             # Immediate-mode OpenGL/GLFW setup screen & live settings overlay
│   ├── record/         # F6 PNG frame recorder
│   └── debug/          # GPU buffer readback utilities
├── src/main/resources/shaders/  # 18 GLSL compute & render shaders + common.glsl
├── src/test/java/               # JUnit 5 tests (SpiceKernelTest)
├── website/                     # Static project showcase page & video captures
└── scripts/                     # Capture encoding & Windows installer scripts
```

---

## Engineering Trade-Offs & Notes

- **SSBO 2 GiB cap:** OpenGL's 32-bit `GL_MAX_SHADER_STORAGE_BLOCK_SIZE` bounds a single 80-byte node buffer to ~26.8M bodies; scaling further would require multi-buffer chunking or Vulkan/storage-buffer device addresses.
- **Parallel merge determinism:** `bh_merge.comp` skips conflicting concurrent merges in the same frame for GPU throughput; smaller timesteps yield deterministic merge ordering.

---

## License

[MIT](LICENSE)
