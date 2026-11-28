FROM nginx:1.27-alpine
COPY conf/00-mapas.conf /etc/nginx/conf.d/00-mapas.conf
COPY conf/snippets/ /etc/nginx/snippets/
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY web/ /usr/share/nginx/html/
EXPOSE 80
HEALTHCHECK --interval=15s --timeout=3s --retries=5 CMD wget -qO- http://127.0.0.1/health || exit 1
