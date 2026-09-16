# family-os-telegram-sender (GramJS/MTProto, TypeScript) — mcp/Dockerfile과 동일한 최소 구성
FROM node:20-slim
WORKDIR /app
COPY package*.json ./
# telegram(GramJS)의 전이 의존성 websocket 패키지가 bufferutil을 필수(비-optional)
# 의존성으로 요구해 node-gyp 네이티브 빌드가 필요하다 — python3/make/g++ 설치 후 제거해
# 이미지 크기 증가를 최소화한다.
RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 make g++ \
    && rm -rf /var/lib/apt/lists/*
RUN npm install
COPY . .
EXPOSE 3000
CMD ["npm", "start"]
