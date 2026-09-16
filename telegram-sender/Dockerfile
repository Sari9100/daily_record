# family-os-telegram-sender (GramJS/MTProto, TypeScript) — mcp/Dockerfile과 동일한 최소 구성
FROM node:20-slim
WORKDIR /app
COPY package*.json ./
RUN npm install
COPY . .
EXPOSE 3000
CMD ["npm", "start"]
