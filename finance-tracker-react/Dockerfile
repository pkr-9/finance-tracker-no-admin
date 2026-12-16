# Stage 1: Build
FROM node:26.15.0-alpine@sha256:86e5f875d14818ce8131f24a3e8936c20694140045b8f03b645e60534852424e AS builder
WORKDIR /app
COPY package*.json .npmrc ./
RUN npm ci
COPY . .
ARG PUBLIC_API_URL=http://localhost:8080/api/v1
ARG PUBLIC_ENVIRONMENT=local
RUN npm run build && npm run configure:runtime -- --api-url "$PUBLIC_API_URL" --environment "$PUBLIC_ENVIRONMENT" && npm run check:bundle

# Stage 2: Serve with NGINX
FROM nginxinc/nginx-unprivileged:stable-alpine@sha256:f5116ed4606f3eb015dd4a8e28cb9b351476dc0ad4bc6e9f93b19cec130cdf03
USER root
RUN apk upgrade --no-cache
RUN apk del nginx nginx-module-geoip nginx-module-image-filter nginx-module-njs nginx-module-xslt && apk add --no-cache nginx=1.30.9-r0
COPY --from=builder /app/dist/assets /usr/share/nginx/html/assets
COPY --from=builder /app/dist/index.html /app/dist/runtime-config.json /app/dist/icon.svg /app/dist/404.html /usr/share/nginx/html/
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY nginx-main.conf /etc/nginx/nginx.conf
COPY --from=builder /app/dist/security-headers.conf /etc/nginx/security-headers.conf
USER 101:101
ENTRYPOINT []
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --retries=3 CMD wget -q -O /dev/null http://127.0.0.1:8080/runtime-config.json || exit 1
CMD ["nginx", "-g", "daemon off;"]
