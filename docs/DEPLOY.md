# Desplegar en producción (Railway)

La API es una imagen Docker que se configura solo con variables de entorno, así que vale cualquier
plataforma de contenedores. Esta guía usa Railway: PostgreSQL, almacenamiento S3 y HTTPS en el mismo sitio.
El perfil `prod` **no arranca si falta una variable obligatoria**; el log dice cuál.

## 1. Crear el proyecto
1. Proyecto nuevo → **PostgreSQL**. Elige una región de la UE (datos personales).
2. **Storage Bucket** para las facturas.
3. Servicio nuevo desde el repositorio de GitHub, rama `main`. Railway detecta el `Dockerfile`.
4. Ajustes del servicio:
   - *Healthcheck path*: `/readyz`. El tráfico no pasa a la versión nueva hasta que responde.
   - *Wait for CI*: activado. Un commit con tests en rojo no se despliega.
   - Una sola instancia: el rate limiting vive en memoria (D-075).
   - Dominio público → puerto `8080`. **No** publiques el `8081` (métricas).

## 2. Variables del servicio
| Variable | Valor |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `PORT` | `8080` |
| `DB_URL` | `jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}` |
| `DB_USERNAME` · `DB_PASSWORD` | `${{Postgres.PGUSER}}` · `${{Postgres.PGPASSWORD}}` |
| `JWT_SECRET` | Uno nuevo: `openssl rand -base64 48`. Cambiarlo invalida los access tokens emitidos |
| `CLIENT_IP_HEADER` | `X-Real-IP` (ver paso 4) |
| `S3_BUCKET` · `S3_ENDPOINT` · `S3_REGION` · `S3_ACCESS_KEY` · `S3_SECRET_KEY` | Pestaña *Credentials* del bucket |
| `MAIL_HOST` · `MAIL_PORT` · `MAIL_USERNAME` · `MAIL_PASSWORD` | Datos SMTP del proveedor de email |
| `MAIL_FROM` | `Hogar <no-reply@tudominio>`, con el dominio verificado en el proveedor (SPF y DKIM) |
| `APP_PUBLIC_URL` | `https://` de la app web: base de los enlaces de los emails |
| `CORS_ALLOWED_ORIGINS` | El mismo origen, si hay versión web |
| `GOOGLE_CLIENT_IDS` | Client IDs de iOS, Android y web, separados por comas |
| `APPLE_CLIENT_IDS` | Bundle ID de iOS y Services ID, separados por comas |
| `APPLE_TEAM_ID` · `APPLE_KEY_ID` · `APPLE_PRIVATE_KEY` | Clave de "Sign in with Apple" (contenido del `.p8`) |

Memoria: reserva 1 GB y define `JAVA_TOOL_OPTIONS=-Xmx256m -XX:+UseSerialGC`; sin límite, la JVM reserva más
memoria cuanto mayor es la máquina.

Opcionales: `DB_POOL_SIZE` (10), `API_DOCS_ENABLED=true` para publicar Swagger UI, `S3_PATH_STYLE=true` si el
proveedor no admite el bucket en el nombre de host, `STORAGE_TYPE=local` con un volumen en vez de S3.

Los secretos se ponen en el panel de la plataforma: nunca en el repositorio, en un issue ni en un chat.

## 3. Copias de seguridad
1. En el volumen de PostgreSQL, activa las copias **diarias y semanales**.
2. Activa también la recuperación a un punto en el tiempo: solo cubre desde que se activa.
3. Las copias del volumen se pierden si se borra el volumen o el proyecto. De vez en cuando, guarda una fuera:
   `pg_dump --format=custom "$DATABASE_URL" > hogar.dump`. Contiene datos personales: cífrala.
4. **Prueba a restaurar** antes de lanzar y cada pocos meses. Restaurar en un servicio nuevo no toca el actual.

Una copia puede contener cuentas borradas después de hacerla: al restaurar, hay que volver a borrarlas.

## 4. Comprobar antes de abrir al público
- `https://<api>/readyz` responde `{"status":"UP"}` y `/swagger-ui.html` no está disponible.
- Registrarse envía el email de verificación, y el enlace abre la app web.
- Subir una factura, descargarla y verla en el bucket.
- **IP real**: con seis intentos de login fallidos desde el móvil (datos) llega un 429, y justo después se puede
  intentar desde la wifi. Si también da 429, la cabecera no trae la IP del usuario: prueba
  `CLIENT_IP_HEADER=X-Forwarded-For`. Usa solo cabeceras que el proxy sobrescriba.
- Borrar una cuenta de prueba que entró con Apple y ver que la app desaparece de los ajustes de Apple.

## Volver atrás
Railway permite volver a un despliegue anterior. Las migraciones no se deshacen: por eso una migración solo
debe añadir, y quitar algo se hace en otra versión, cuando la anterior ya no lo use.
