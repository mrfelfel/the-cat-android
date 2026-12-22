import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  // Relative asset URLs: the same build runs from Vite in the browser and from
  // file:///android_asset/cat-react/index.html inside the app.
  base: './',
  plugins: [react()],
  build: {
    // Android WebView blocks module scripts loaded over file://; ship one
    // classic IIFE bundle instead of ESM + modulepreload.
    target: 'es2018',
    modulePreload: false,
    cssCodeSplit: true,
    // Fonts become data URIs: the CSS is inlined into the JS bundle, so relative
    // url() would resolve against index.html instead of assets/ and Vite's
    // URL() bootstrap throws on file://.
    assetsInlineLimit: 1024 * 1024,
    rollupOptions: {
      output: { format: 'iife', inlineDynamicImports: true },
    },
  },
  server: {
    port: 5175,
    proxy: {
      '/api': 'http://localhost:5174',
      '/rpc': { target: 'ws://localhost:5174', ws: true },
    },
  },
});
