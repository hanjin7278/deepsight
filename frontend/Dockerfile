# 阶段 1：构建 React + Vite 静态产物（从 deepsight 根目录执行 docker build -f frontend/Dockerfile .）
FROM node:22-alpine AS builder
WORKDIR /build

COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci

COPY frontend/ ./
RUN npm run build

# 阶段 2：Nginx 静态托管与后端 SSE 反代网关
FROM nginx:1.27-alpine
COPY --from=builder /build/dist /usr/share/nginx/html
COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
