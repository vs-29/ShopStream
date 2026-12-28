import react from '@vitejs/plugin-react';
import { defineConfig, type ProxyOptions } from 'vite';

// The browser talks only to Vite, on port 5173. Vite passes each call on to the service that owns it.
const orderService: ProxyOptions = {
  target: 'http://localhost:8081',
  // When the Order service stops in the middle of an answer, hang up on the browser too. Vite does not do this
  // by itself, and the page would keep saying "Live" until it notices the silence.
  configure: (proxy) => {
    proxy.on('proxyRes', (fromService, _request, toBrowser) => {
      fromService.on('close', () => {
        if (!fromService.complete) toBrowser.destroy();
      });
    });
  },
};
const inventoryService = 'http://localhost:8082';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/api/auth': orderService,
      '/api/orders': orderService,
      '/api/products': inventoryService,
    },
  },
});
