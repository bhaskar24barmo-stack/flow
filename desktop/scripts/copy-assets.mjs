import fs from "node:fs";
import path from "node:path";
import { buildSync } from "esbuild";

const srcDir = path.resolve("src/renderer");
const outDir = path.resolve("dist/renderer");
fs.mkdirSync(outDir, { recursive: true });

for (const file of fs.readdirSync(srcDir)) {
  if (file.endsWith(".html") || file.endsWith(".css") || file.endsWith(".png") || file.endsWith(".svg")) {
    fs.copyFileSync(path.join(srcDir, file), path.join(outDir, file));
  }
}

buildSync({
  entryPoints: [
    path.resolve("src/renderer/overlay.ts"),
    path.resolve("src/renderer/studio.ts"),
  ],
  outdir: outDir,
  bundle: true,
  platform: "browser",
  format: "iife",
  target: ["chrome130"],
  minify: false,
});
