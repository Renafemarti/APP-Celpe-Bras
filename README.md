# Celpe-Bras App

Simulador da parte oral do Celpe-Bras: conversa por voz com um interlocutor de IA (~20 min) e relatório com notas, nível estimado e feedback. A nota é uma estimativa educacional, não oficial.

## Arquitetura

```
App Android ── GET /session ───────────▶ Backend (FastAPI, Render) ── token temporário ──▶ Gemini
App Android ══ WebSocket (áudio) ═══════════════════════════════════════════════════════▶ Gemini Live
App Android ── POST /avaliacao ────────▶ Backend ── áudio + transcrição ───────────────▶ Gemini
```

- `app/`: app Android (Java 17).
- `backend/`: API FastAPI. A chave do Gemini fica só aqui.

## Rodar o app

1. Clone o repositório e abra no Android Studio.
2. Gradle JDK: **jbr-17** (ou jbr-21).
3. Na raiz do projeto, copie o arquivo de exemplo (o `local.properties` é ignorado pelo Git):

   ```
   copy local.properties.example local.properties
   ```

   Depois abra o `local.properties` e preencha:

   - **Backend local:** `api.base.url` com `http://10.0.2.2:8000` (emulador) ou `http://IP_DO_SEU_PC:8000` (celular na mesma rede)

4. Execute em um celular Android 8.0+ (ou emulador com microfone) e permita o microfone.

No servidor hospedado, a primeira conexão pode levar ≈1 min (o servidor fica adormecido).

## Backend local (opcional)

```
cd backend
python -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
copy .env.example .env      # preencha GEMINI_API_KEY
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Depois, ajuste o `api.base.url` no `local.properties` como indicado no passo 3.
