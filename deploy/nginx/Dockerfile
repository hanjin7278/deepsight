# 构建前端静态产物并组装 Nginx 网关镜像
FROM node:22-alpine AS fe_builder
WORKDIR /build

COPY frontend/package.json frontend/package-lock.json ./
# 使用 npmmirror 加速依赖下载（国内服务器）
RUN npm ci --registry=https://registry.npmmirror.com

COPY frontend/ ./
RUN npm run build

FROM nginx:1.27-alpine
COPY --from=fe_builder /build/dist /usr/share/nginx/html
COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
