# Stage 1: Node turns our TypeScript into plain files for the browser
FROM node:22-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# Stage 2: nginx, a small web server, hands out those files. This version of nginx already runs as a non-root user.
FROM nginxinc/nginx-unprivileged:stable-alpine
LABEL org.opencontainers.image.source=https://github.com/vs-29/ShopStream
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist /usr/share/nginx/html
