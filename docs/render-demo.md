# Demo de Tickit en Render y Supabase

El servicio de Render usa Docker y el plan Free. PostgreSQL vive en un proyecto Supabase Free dedicado a la demo. [Render Free](https://render.com/docs/free) · [Supabase Free](https://supabase.com/pricing)

1. Crea o abre el proyecto de demo en Supabase. Para la base por JDBC, deja desactivada la Data API. En **Connect**, selecciona **Session pooler** y toma el host y el usuario de la conexión en el puerto 5432. [Conexiones PostgreSQL de Supabase](https://supabase.com/docs/guides/database/connecting-to-postgres)
2. Desde Render, despliega el Blueprint `render.yaml` de la rama `codex/render-demo`. Confirma que la vista previa muestra un único servicio web Free. [Desplegar Blueprint](https://render.com/deploy?repo=https://github.com/TickIt-Project/back-end/tree/codex/render-demo)
3. Completa los secretos directamente en Render. `SUPABASE_POOLER_HOST` contiene solo el host del pooler. `DB_USERNAME` contiene el nombre de usuario completo, normalmente `postgres.<project-ref>`. `DB_PASSWORD` es la contraseña de PostgreSQL del proyecto. Render genera `JWT_SECRET` automáticamente.
4. Verifica que `/healthz` devuelve 204 y que Swagger abre en `/swagger-ui/index.html`. El servidor crea el esquema privado `tickit` y las tablas al arrancar. La demo parte de una base vacía y admite reportes de texto. Las subidas de imágenes requieren habilitar Cloudinary con sus propias credenciales.

El servicio de Render entra en reposo después de 15 minutos sin tráfico. Supabase puede pausar proyectos Free después de una semana de baja actividad. [Límites de Render](https://render.com/docs/free) · [Pausa en Supabase](https://supabase.com/docs/guides/platform/free-project-pausing)
