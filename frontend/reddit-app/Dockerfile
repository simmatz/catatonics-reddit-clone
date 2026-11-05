FROM docker.io/library/node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
ENV NODE_OPTIONS="--max-old-space-size=1024"
RUN npm run build

FROM docker.io/library/nginx:1.30-alpine
COPY security-headers.conf /etc/nginx/security-headers.conf
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /src/dist/reddit-app/browser /usr/share/nginx/html
EXPOSE 80
