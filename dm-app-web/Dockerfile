# syntax=docker/dockerfile:1.7
# Production image: static build served by nginx; /v1 is proxied to the API gateway (same origin, no CORS).
#   docker build -t dm/dm-app-web --build-arg VITE_SUPPORT_WHATSAPP=<number> dm-app-web
#   docker run -p 3000:80 -e API_GATEWAY_URL=http://api-gateway:8080 dm/dm-app-web

FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
# live API in production (no MSW worker is started; mockServiceWorker.js is removed below)
ENV VITE_API_MODE=live VITE_API_BASE_URL=/v1
# optional: overrides the number in .env
ARG VITE_SUPPORT_WHATSAPP
# source maps are removed too: they would publish the source code
RUN npm run build && rm -f dist/mockServiceWorker.js && find dist -name '*.map' -delete

FROM nginx:1.30-alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY nginx-security-headers.inc.template /etc/nginx/templates/security-headers.inc.template
# CSP_IMG_SRC: narrow it to the photo CDN once there is one, e.g. https://cdn.dailymarket.com.my
ENV API_GATEWAY_URL=http://api-gateway:8080 \
    CSP_IMG_SRC=https: \
    CSP_FORM_ACTION=https://*.ipay88.com.my
EXPOSE 80
HEALTHCHECK --interval=30s --timeout=3s CMD wget -qO- http://127.0.0.1/healthz || exit 1
