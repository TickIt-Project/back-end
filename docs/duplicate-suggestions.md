# Sugerencias de tickets duplicados

El prototipo usa Gemma 4 26B en Cloudflare Workers AI. La inferencia se ejecuta en Cloudflare y el backend conserva las sugerencias y sus revisiones. Usa tickets sintéticos en esta prueba, porque el título y la descripción se envían al proveedor. [Modelo](https://developers.cloudflare.com/workers-ai/models/gemma-4-26b-a4b-it/) · [Política de datos](https://developers.cloudflare.com/workers-ai/platform/data-usage/)

## Activación local

1. Usa una cuenta con **Workers Free**. Obtén el ID de la cuenta y un token limitado a Workers AI desde **Use REST API**. El plan gratuito incluye 10.000 neuronas al día. Cloudflare corta las solicitudes al agotar la cuota. [Configuración REST](https://developers.cloudflare.com/workers-ai/get-started/rest-api/) · [Cuota](https://developers.cloudflare.com/workers-ai/platform/pricing/)
2. Configura `CLOUDFLARE_ACCOUNT_ID`, `CLOUDFLARE_API_TOKEN` y `TICKIT_DUPLICATES_ENABLED=true` mediante variables del proceso o un `.env` local ignorado por Git. Para probar, usa una base PostgreSQL desechable.
3. Inicia el backend y usa el flujo de soporte. El prototipo está desactivado por defecto y la rama desplegada sigue siendo `codex/render-demo`.

Al activar el prototipo, se deshabilita el detector automático anterior. Soporte inicia el análisis, que acepta tickets cortos en español o inglés. Cada llamada compara un ticket con hasta ocho tickets recientes de la misma empresa. Cloudflare recibe títulos, hasta 600 caracteres por descripción y números de candidato. Cada instancia ejecuta un análisis a la vez.

## API de soporte

Usa un JWT de un usuario `IT_MEMBER` o `IT_HEAD`. La empresa se resuelve a partir del usuario autenticado. La ruta base es `/api/v1/issue-reports/{issueReportId}/duplicate-suggestions`.

| Método y ruta relativa | Resultado |
| --- | --- |
| `POST /scan` | Compara el ticket y guarda las coincidencias nuevas como `PENDING`. La espera del modelo tiene un límite de 60 segundos. |
| `GET` en la ruta base | Lista las sugerencias guardadas. |
| `PATCH /{suggestionId}` | Registra `{"decision":"CONFIRMED"}` o `{"decision":"REJECTED"}`. |

La revisión guarda quién decidió y cuándo. Los tickets conservan sus identificadores, estados y contenido. Repetir la misma decisión devuelve el resultado guardado y una decisión opuesta devuelve 409. Si Workers AI falla o devuelve una respuesta inválida, el análisis devuelve 503. El límite de solicitudes del proveedor o un análisis concurrente devuelve 429. El backend hace una llamada por análisis y no reintenta automáticamente.

## Prueba de integración

Con una base PostgreSQL desechable, exporta `TICKIT_TEST_DB_URL`, `TICKIT_TEST_DB_USERNAME` y `TICKIT_TEST_DB_PASSWORD` y ejecuta `mvnw.cmd -Dtest=IssueDuplicateSuggestionTests test`. La prueba usa respuestas simuladas de Cloudflare y tickets sintéticos para verificar el contrato HTTP, el aislamiento por empresa y la revisión de sugerencias.

En el Playground oficial, Gemma 4 identificó como duplicada la pantalla de pago que quedaba en blanco tras confirmar una tarjeta, descrita en español e inglés. Descartó una pantalla en blanco en el perfil y un pago rechazado por tarjeta vencida. En un segundo caso, devolvió una lista vacía para un código de recuperación que nunca llegó frente a un código que sí llegó pero expiró y otros avisos de correo.

El Playground verifica el comportamiento del modelo en estos casos. Para verificar la llamada autenticada desde Java, activa la función con las credenciales de Workers Free y ejecuta `POST /scan` con tickets sintéticos.
