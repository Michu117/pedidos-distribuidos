# Compila el frontend y lo sirve con Nginx, que tambien reparte /api y /ws.
FROM node:22-alpine AS frontend
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend .
# true: la pagina usa datos-ejemplo.json y no llama a los servicios
ARG VITE_DATOS_EJEMPLO=false
ENV VITE_DATOS_EJEMPLO=${VITE_DATOS_EJEMPLO}
RUN npm run build

FROM nginx:1.28-alpine
COPY gateway/nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=frontend /app/dist /usr/share/nginx/html
HEALTHCHECK --interval=5s --timeout=4s --retries=5 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/health || exit 1
