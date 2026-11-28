import { defineConfig, type Plugin } from "vite";
import react from "@vitejs/plugin-react";
import fs from "node:fs";
import path from "node:path";

const BASE = "/fujifilm-recipe-creator/";

function copyDirSync(src: string, dest: string) {
  if (!fs.existsSync(src)) return;
  fs.mkdirSync(dest, { recursive: true });
  for (const entry of fs.readdirSync(src, { withFileTypes: true })) {
    const s = path.join(src, entry.name);
    const d = path.join(dest, entry.name);
    if (entry.isDirectory()) {
      copyDirSync(s, d);
    } else {
      fs.copyFileSync(s, d);
    }
  }
}

function fujiAssetsPlugin(): Plugin {
  const repoRoot = path.resolve(__dirname, "..");
  const buildVersion = process.env.GITHUB_SHA?.slice(0, 7) || String(Date.now());
  const builtAt = new Date().toISOString();

  return {
    name: "fuji-assets-plugin",
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        const urlPath = (req.url || "").split("?")[0];
        const rel = urlPath.startsWith(BASE) ? urlPath.slice(BASE.length) : urlPath.replace(/^\/+/, "");
        if (rel === "version.json") {
          res.setHeader("Content-Type", "application/json");
          res.end(JSON.stringify({ version: buildVersion, builtAt }));
          return;
        }
        if (rel.startsWith("recipes/") || rel.startsWith("assets/recipe-previews/")) {
          const target = path.join(repoRoot, rel);
          if (fs.existsSync(target) && fs.statSync(target).isFile()) {
            const ext = path.extname(target).toLowerCase();
            res.setHeader(
              "Content-Type",
              ext === ".json" ? "application/json; charset=utf-8" : ext === ".jpg" || ext === ".jpeg" ? "image/jpeg" : "application/octet-stream"
            );
            fs.createReadStream(target).pipe(res);
            return;
          }
        }
        next();
      });
    },
    writeBundle(options) {
      const outDir = options.dir || path.resolve(__dirname, "dist");
      copyDirSync(path.join(repoRoot, "recipes"), path.join(outDir, "recipes"));
      copyDirSync(path.join(repoRoot, "assets", "recipe-previews"), path.join(outDir, "assets", "recipe-previews"));
      fs.writeFileSync(
        path.join(outDir, "version.json"),
        JSON.stringify({ version: buildVersion, builtAt }, null, 2),
        "utf-8"
      );
    },
  };
}

export default defineConfig({
  base: BASE,
  plugins: [react(), fujiAssetsPlugin()],
  define: {
    __APP_VERSION__: JSON.stringify(process.env.GITHUB_SHA?.slice(0, 7) || "dev"),
  },
});
