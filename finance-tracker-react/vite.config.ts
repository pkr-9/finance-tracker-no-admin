import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const version = JSON.parse(readFileSync(new URL('./package.json', import.meta.url), 'utf8')).version;
const root = fileURLToPath(new URL('.', import.meta.url)).replaceAll('\\', '/');

export default defineConfig({
  plugins: [
    react(),
    { name: 'bundle-module-inventory', generateBundle(_options, bundle) {
      const modules = Object.values(bundle).flatMap(item => item.type === 'chunk' ? Object.keys(item.modules).map(id => id.replaceAll('\\', '/').replace(root, '')) : []);
      this.emitFile({ type: 'asset', fileName: '.vite/modules.json', source: JSON.stringify(modules) });
    } },
  ],
  build: {
    outDir: 'dist',
    manifest: true,
  },
  define: { __APP_VERSION__: JSON.stringify(version) },
});
