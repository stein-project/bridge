# Stein GFX

Stein GFX is the Bridge's only renderer: the game's drawing is captured and drawn by `dev.xavier.stein.gfx`
on its own device API, with one of two backends:

- **Vulkan** (the default), with no OpenGL context in the game's window;
- **OpenGL 4.1+ core** (4.6 when available). The driver has no fixed-function pipeline there, so nothing may
  draw through it, not even by mistake.

The game's fixed-function pipeline (a compatibility context with the game's own drawing) no longer exists. This
page records which code belongs to which part, so a change to rendering does not break the backend you are not
looking at.

## How the backend is chosen

1. `SteinBackend.requested()` decides once per start: `-Dsteinbridge.gfx.api=vulkan|opengl` for a session,
   else the choice saved in `config/stein-graphics.properties` (the "API" row of the video options, or the Stein
   Client), else Vulkan. A saved Vulkan whose last start died in its first seconds goes back to OpenGL.
2. `org.lwjgl.opengl.Display.create` tries the API asked for first and the other one when it cannot run:
   `SteinVkWindow.create` (Vulkan 1.2 with dynamic rendering, `Win.vulkan`) and a core context (4.6, then 4.1).
   When neither runs, `SteinNoGraphics` shows the player a message in the game's language
   (`steinlens.graphicsApi.none*`) and the game closes. `-Dsteinbridge.diag.noGraphics=true` acts as if
   neither were there, to check that message.
3. `SteinGfxOptions.VULKAN` is read once, when the class loads (after the window exists). The
   `-Dsteinbridge.gfx.<feature>` keys (lazyState, ownPose, textCache...) turn one piece off at a time.
4. F3 shows the result, from `SteinGfxOptions.describe()`: `Stein GFX, OpenGL 4.6 core` or
   `Stein GFX, Vulkan 1.3...`.

The choice is fixed for the whole run; there is no in-game switch.

## Classes

### API and OpenGL backend

| Class | What it does |
|---|---|
| `SteinDevice`, `SteinCaps`, `SteinFormat`, `SteinFence` | Entry point of the graphics API, what the device can do, vertex/texture formats, GPU fence |
| `SteinBuffer`, `SteinTexture`, `SteinSampler`, `SteinRenderTarget`, `SteinNativeBuffer` | GPU resources of the API and their native scratch memory |
| `SteinRenderPass`, `SteinCommands`, `SteinPipeline`, `SteinPipelineCache`, `SteinShader`, `SteinVertexLayout` | A pass, its commands, closed draw state, shader stages, vertex layout |
| `gl.SteinGlDevice` | The OpenGL backend of the API |
| `gl.SteinGlBuffer`, `gl.SteinGlTexture`, `gl.SteinGlSampler`, `gl.SteinGlRenderTarget`, `gl.SteinGlVao`, `gl.SteinGlFence`, `gl.SteinGlFenceBatch`, `gl.SteinGlFormats` | OpenGL objects and format translation |
| `gl.SteinGlPipeline`, `gl.SteinGlCommands` | Pipeline on OpenGL; one immediate OpenGL pass |
| `gl.SteinGlBindings`, `gl.SteinGlBindPoints`, `gl.SteinGlPassBindings`, `gl.SteinGlPassFixed`, `gl.SteinGlPassRules`, `gl.SteinGlLimits`, `gl.SteinGlGame` | Binding and state tracking around a pass, shared limits and rules, the game as seen by the backend |
| `gl.SteinGlFrame`, `gl.SteinGlRecorder`, `gl.SteinGlReplay`, `gl.SteinGlOpList`, `gl.SteinGlOps` | The recorded frame: passes become command lists, replayed at the end of the frame or at a sync point (needs GL 4.5) |

### Renderer (what the game draws, on the API)

| Class | What it does |
|---|---|
| `SteinTerrain`, `SteinTerrainLayers`, `SteinTerrainPipelines`, `SteinTerrainRegion`, `SteinTerrainSlice`, `SteinChunkFade`, `SteinTerrainPrep` | The world: chunk geometry in region buffers, one indirect draw per region and layer, fade-in; layers converted on the build thread |
| `SteinSky` | Sky, recorded in strict order with fixed VBOs |
| `SteinParticles`, `SteinParticleCull` | Base drawing of a particle; the ones outside the view left out |
| `SteinEntityDeferred`, `SteinDeferredFrame`, `SteinDeferredGroups`, `SteinDeferredKeys`, `SteinDeferredLights`, `SteinDeferredResources`, `SteinDeferredSessions`, `SteinDeferredStats`, `SteinInstanceWriter`, `SteinParallelWrites` | Deferred entities: the entity pass, HUD and screens recorded as data and drawn per state group |
| `SteinDeferredModel`, `SteinDeferredDynamic`, `SteinDeferredNames`, `SteinDeferredPose`, `SteinDeferredRetained`, `SteinDeferredText` | Recording of model parts, dynamic geometry, name tags, poses, retained tiles and resident text |
| `SteinEntityBatch`, `SteinGlintMerge` | Opaque groups drawn as one instanced command per part (instances gathered in compute); the armor glint's two passes in one |
| `SteinStaticGeometry`, `SteinCaptureFormat`, `SteinVertexConverter`, `SteinTexGen`, `SteinTextureArrays`, `SteinTextureFilters` | Tessellator capture support: fixed geometry on the GPU, vertex conversion, texgen on the CPU, texture arrays, filter bookkeeping |
| `SteinPlayerPose`, `SteinPlayerPoseCollect`, `SteinPlayerPoseCompute`, `SteinPlayerPoseModels`, `SteinPlayerPoseGame`, `SteinPlayerPoseJobs`, `SteinPlayerPoseEndState`, `SteinPoseWorkers`, `SteinPoseGpu`, `SteinPoseGpuFill`, `SteinPlayerPoseOrder`, `SteinHeldItem` | Players' pose computed by us (CPU threads or GPU) and held items |
| `SteinTileRetain`, `SteinTileEntry`, `SteinTileKey`, `SteinTileState`, `SteinTileGame`, `SteinCameraCorrection` | Retained tile entities re-emitted without running their renderers |
| `SteinNameLabels`, `SteinLabelContext`, `SteinLabelEmit`, `SteinLabelKinds`, `SteinLabelSlots`, `SteinLabelTail`, `SteinLabelTemplates`, `SteinLabelStats`, `SteinLabelCheck` | Name tags built directly, without the game's surrounding code |
| `SteinTextCache`, `SteinTextRecorder`, `SteinTextReplay`, `SteinTextGpu`, `SteinTextBackgrounds`, `SteinOwnText` | Cached text (names, signs, the mods' HUD) and names on the GPU |
| `SteinGameState` | The game's drawing state read from the GlStateManager cache without asking the driver |

### Diagnostics and tests

`SteinGfxSelfTest`, `SteinGfxApiTest`, `SteinPassTiming`, `SteinSegmentCheck`, `SteinPlayerPoseCheck`,
`SteinPlayerPoseGpuCheck`, `SteinTileCheck`, `SteinTextCacheCheck`, `SteinTextCacheStats`,
`SteinTextGpuStats`, `gl.SteinGlAudit`, `gl.SteinGlFrameCheck`,
`gl.SteinGlFrameDump`, `gl.SteinGlFrameStats`, `gl.SteinGlGpuTiming`, `gl.SteinGlOpTiming`,
`gl.SteinGlPassCheck`, `gl.SteinGlPassTiming`, `gl.SteinGlTimestampRing`, `gl.SteinGlOptions`:
self-tests, per-pass timing and the `-Dsteinbridge.gfx.*Check` verification modes.

## Vulkan

Stein GFX with the second backend of the same device API, chosen by `SteinBackend` (the "API" row of the
video options, saved in `config/stein-graphics.properties`; `-Dsteinbridge.gfx.api` for a session). Vulkan
is the default; when Vulkan does not start, or the last start with it died in its first seconds, the game
opens with OpenGL and the video options say why.

- The backend, `gfx/vk`: `SteinVkDevice` (with `SteinVkInstance`, `SteinVkProbe`, `SteinVkMemory`,
  `SteinVkDefaults`, `SteinVkStaging`, `SteinVkDescriptors`, `SteinVkTransfers`, `SteinVkPipelineCacheFile`,
  `SteinVkCacheSave`), `SteinVkQueue` (the thread that submits and presents),
  `SteinVkBuffer`, `SteinVkTexture`, `SteinVkSampler`, `SteinVkPipeline`, `SteinVkRenderTarget`,
  `SteinVkCommands`, `SteinVkFence`, `SteinVkBarriers`, `SteinVkFormats`, `SteinVkOptions`, `SteinVkDebug`.
- The window, `vk.SteinVkWindow` and `vk.SteinVkSwapchain`: no OpenGL context in the game's window (a hidden
  one absorbs the OpenGL calls of mods that call it directly), the frame presented at `Display.update`.
- The game's OpenGL objects on the API, `gfx/game`: `SteinGameGl` (the entry points), `SteinGameTextures`,
  `SteinGameTexture`, `SteinGameSamplers`, `SteinGameFramebuffers` (with the window's framebuffer 0). On
  OpenGL every entry point is the original call.
- Classes shared with OpenGL take a `SteinGfxOptions.VULKAN` branch where they would reach the driver
  (`SteinCoreGl`, `SteinLazyGl`, `SteinGlTrack`, `GLCompat`, `CloudCache`, `FontBatch`, `SteinTextureArrays`,
  `SteinTextureFilters`, `GLMatrix`, `GLContext`, `Display`).

## Shared engine classes

These sit between the game and Stein GFX and serve both backends:

| Class | What it does |
|---|---|
| `org.lwjgl.opengl.Display` | Creates the window for the backend; submits the recorded frame and presents at the end of the frame |
| `SteinGfxOptions` | The `-Dsteinbridge.gfx.*` keys and the F3 line |
| `SteinCoreGl` | The game's fixed-function calls: tracked in Java (projection, lights, fog colour) or dropped |
| `GLMatrix` | MODELVIEW and TEXTURE stacks in Java; Stein GFX reads them, nothing is sent to a driver |
| `ChunkArena` | Hooks that hand the chunks' geometry to `SteinTerrain` |
| `ModelBatch` | Captures the model parts' geometry for `SteinModelInstancer`; its `flush`/`restore` hooks before every game GL call send the deferred state first |
| `FontBatch` | Text batches feed `SteinTextCache` and the recorded passes |
| `CloudCache` | A copy of the clouds kept in the fixed geometry, drawn by the API |
| `ItemModelCache` | Records the item geometry and draws it through the API |
| `DirectRender` | Draws the world and GUI straight to the window; no post-processing shaders nor entity outlines |
| `LightCache` | Cached entity light and the entity brightness shortcut |
| `SteinTessCapture` | Captures `Tessellator.draw` as data |
| `SteinLazyGl` | Defers state changes during a recorded pass |
| `SteinGlTrack` | Tracks the state the recorded pass needs |
| `SteinEntityInstancer` | Model parts per instance in the deferred entity pass |
| `gl.SteinGlDebug` | Driver debug output (`-Dsteinbridge.gfx.glDebug`) |

## Pipeline-independent engine classes

These have no Pipeline line because they do not change how anything is drawn: chunk building and
search (`Chunk*` except `ChunkArena`), network and threads (`Net`, `NetAddress`, `PacketLog`,
`Watchdog`, `ServerWatch`, `TaskPost`, `AsyncSkins`, `SoundGuard`, `SoundListener`, `ClientSettings`,
`ThreadPriorities`), the client's relight (`ClientLight`, `ClientLightCheck`), game-logic caches
(`ActiveChunks`, `BiomeColors`, `BiomeLock`, `BlockMath`, `DataWatchers`, `Facings`, `IntCachePool`, `EnchCache`, `EntityFlags`, `FontIndex`,
`NameCache`, `PlayerInfoCache`, `TextureLookup`, `SignText`, `ArmorTextures`, `CraftingInit`, `AngleTable`, `Particles`, `Rain`), the game fix
`PlayerUnload`, state and
option plumbing (`EngineOptions`, `CheckReport`, `FrameTime`, `KeyBindings`, `Mat4`, `Obf`, `Sprint`,
`TextHook`, `Visuals`, `OldAnimations`). The built-in benchmark (`bridge/bench`, [BENCHMARK.md](BENCHMARK.md)) only
measures: its counters sit in both backends, and do nothing without `-Dsteinbridge.bench`. `HudBatch` and `ArmorGlint` batch the game's own calls
through the GlStateManager and the Tessellator, which Stein GFX captures.

## Rules for changes

- **Any rendering change must work on both backends.** If your change only makes sense on one, gate it with
  `SteinGfxOptions.VULKAN` and make the other keep doing exactly what it did.
- **Never call fixed-function GL directly.** In the core context LWJGL does not load those functions and
  calling one aborts the JVM. Go through `SteinCoreGl`.
- **Verify both.** Build the Loader next to this repository and run `./gradlew verify -Pstein.world=<world>` in
  the loader. It plays the world three times: `gfx` (OpenGL with every engine and Stein GFX check), `gpu` (the
  GPU pose against the CPU one) and `vulkan` (Vulkan, with the checks that do not read the OpenGL driver and
  without the hidden OpenGL context). A change is not done until all three pass.
- **No OpenGL call outside the backend and `SteinGameGl`.** With Vulkan there is no OpenGL context; a
  call that reaches LWJGL's OpenGL there aborts the JVM (the `vulkan` run of verify finds it).
- **Keep this page up to date** when a class starts or stops serving a backend.
- **Patcher rules** (`patcher/redirects-*.tsv`):
  - `redirects-opt.tsv`: the engine optimizations and the Stein GFX hooks (`GLMatrix`, `SteinCoreGl`,
    `FontBatch`, `ItemModelCache`, `CloudCache`, `LightCache`, `ChunkArena`, `SteinEntityDeferred`,
    `SteinLazyGl`, `SteinGlTrack`, `SteinTessCapture`, `SteinPlayerPose`, `SteinSky`, `SteinParticles`,
    `SteinTextCache`, `SteinGameState`, `SteinTextureArrays`); the `Chunk*`, `DataWatchers`, `NameCache` and
    similar rules do not touch drawing. The rules to `gfx/game/SteinGameGl` (the game's remaining OpenGL
    calls: textures, framebuffers, buffers, shaders, queries) are not optimizations: on OpenGL each is the
    original call, and on Vulkan the emulation.
  - `redirects-batch.tsv` (generated by `tools/gen-batch-rules.sh`): the `ModelBatch` hooks before every
    game OpenGL call (they send Stein GFX's deferred state first), the capture rules for model-part lists,
    and the `bct.a` rule to `SteinEntityInstancer`.
  - `redirects-modgl.tsv`: mods that call GL11 directly. Matrix calls go to `GLMatrix`; fixed-function
    calls (`glBegin`, `glEnd`...) go to `SteinCoreGl`, which drops them so a mod cannot abort the JVM.
  - `redirects-mods.tsv`: events for mods and the visual options (`GameHooks`, `Visuals`,
    `OldAnimations`), `DirectRender` and the `SteinEntityDeferred` HUD/screen hooks.
  - `redirects-mc.tsv` and `redirects-al.tsv`: compatibility (shader source, client brand, OpenAL); not
    rendering.
