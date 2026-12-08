FROM node:22-alpine

ENV NODE_ENV=production \
    NODE_OPTIONS=--max-old-space-size=384 \
    UV_THREADPOOL_SIZE=4

WORKDIR /app

COPY --chown=node:node package.json ./
COPY --chown=node:node src ./src

USER node
EXPOSE 8080

CMD ["node", "--enable-source-maps", "src/server.mjs"]
