FROM postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73
RUN apk add --no-cache python3 py3-bcrypt tzdata \
    && addgroup -g 10001 seed && adduser -D -u 10001 -G seed seed
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PGCONNECT_TIMEOUT=10
WORKDIR /app
COPY dataset.py seed.py accounts.py ./
USER 10001:10001
ENTRYPOINT ["python3", "/app/seed.py"]
CMD ["seed"]
