/* Copies the production build into the app's assets. Run after `vite build`. */
const fs = require('fs');
const path = require('path');

const src = path.join(__dirname, 'dist');
const dest = path.resolve(__dirname, '../TMessagesProj/src/main/assets/cat-react');

if (!fs.existsSync(path.join(src, 'index.html'))) {
  console.error('dist/index.html missing — run vite build first');
  process.exit(1);
}

fs.rmSync(dest, { recursive: true, force: true });
fs.cpSync(src, dest, { recursive: true });

// file:// + WebView refuses module scripts; the bundle is a single IIFE, so a
// classic defer tag runs it with no CORS or module-resolution rule involved.
const indexFile = path.join(dest, 'index.html');
const html = fs.readFileSync(indexFile, 'utf8')
  .replace(/<script type="module" crossorigin src="([^"]+)"><\/script>/g, '<script defer src="$1"></script>');
fs.writeFileSync(indexFile, html);

console.log('cat-web →', path.relative(path.resolve(__dirname, '..'), dest));
