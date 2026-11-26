# CELPE-Bras Oral (versão refatorada)

App Android (Java) para praticar a Parte Oral do CELPE-Bras conversando por voz com um interlocutor de IA
(Gemini Live) e receber uma avaliação ao final (Gemini Flash). A tela de conversa segue o protótipo
(`Prototipo_App_CELPE_BRAS.pdf`, página 3).

```
┌──────────────┐   GET /session            ┌───────────────┐
│  App Android │ ────────────────────────▶ │    Backend    │  (FastAPI, guarda a chave)
│              │ ◀── ws_url + setup ────── │               │
│  mic / alto- │                           └──────┬────────┘
│  falante     │   WebSocket (direct)             │ POST /v1beta/auth_tokens
│              │ ═══════════════════▶ Gemini Live │
│              │   ou (proxy) ═▶ /ws/live ═▶ Gemini Live
│              │   POST /avaliacao (WAV + transcrição) ▶ Gemini Flash ▶ relatório JSON
└──────────────┘
```

## 1. Rodar o backend

```bash
cd backend
python -m venv .venv && source .venv/bin/activate        # Windows: .venv\Scripts\activate
pip install -r requirements.txt
cp .env.example .env                                     # edite e coloque a GEMINI_API_KEY
python diagnose.py                                       # <- teste o Gemini ANTES de abrir o app
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

`diagnose.py` valida chave, modelos, emissão do token efêmero e uma conversa Live real, mostrando o erro
**exato** do Google em cada etapa. Se o token efêmero falhar mas o teste "proxy" passar, ponha
`LIVE_TRANSPORT=proxy` no `.env` e reinicie: o app passa a conversar através do backend, sem token.

> A chave `GEMINI_API_KEY` já circulou em arquivos anteriores. **Revogue-a** no Google AI Studio e crie outra.

## 2. Rodar o app

1. Copie `local.properties.example` para `local.properties` e ajuste `api.base.url`
   (emulador: `http://10.0.2.2:8000`; celular físico: `http://IP_DO_PC:8000`, na mesma rede Wi-Fi;
   libere a porta 8000 no firewall do PC).
2. Abra a pasta no Android Studio (o Gradle Wrapper 8.9 já está incluído) e execute em um aparelho.
3. Toque em **Começar a falar**, permita o microfone e converse. **Use fones** para evitar eco.
4. **Encerrar conversa** → o app envia a gravação, mostra "Avaliando…" e abre o resultado.
