# 3D Character Assets & Licenses

## Included Placeholder Model
- **`whisper_orb.glb`**: Generated specifically for WhisperFlow AI and dedicated to the public domain under **CC0 1.0 Universal**.
  - Nodes: `Root`, `Body`, `Head`, `Feet`, `Jaw`, `EyeL`, `EyeR`
  - Animation clips: `idle`, `listen`, `think`, `talk`, `sleep`, `walk`

## Adding Custom `.glb` Characters
1. Export a glTF 2.0 binary `.glb` model with embedded textures/materials (keep under ~5 MB and <25k triangles for smooth overlay performance).
2. Place the `.glb` file in `android/app/src/main/assets/characters/`.
3. Register it in `manifest.json` with its clip names (`idle`, `listen`, `think`, `talk`, `sleep`, `walk`) and optional `jawNodeName` for voice-driven mouth motion.
4. Record the asset author and license here before distributing.
