# Build from the repository root: docker build -f app/Dockerfile .
FROM node:24-alpine AS build
WORKDIR /src/app
COPY app/package.json app/package-lock.json ./
RUN npm ci
COPY app/ .
# the type check includes the tests, which read the shared KDIGO fixture
COPY shared/ ../shared/
ARG VITE_CLIENT_ID
RUN npm run build

FROM nginx:alpine
COPY --from=build /src/app/dist /usr/share/nginx/html
EXPOSE 80
