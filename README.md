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

## 3. O que foi refeito e por quê

| Problema na versão anterior | Correção |
|---|---|
| O Live API entrega JSON em frames **binários**; o app só tratava texto, então nunca recebia o `setupComplete` e ficava "conectando" | `LiveSocket` trata texto **e** binário, tem timeout de 15 s para o `setup` e mostra o motivo real de qualquer falha/fechamento |
| Abertura da conversa por `clientContent`, que os modelos Live atuais tratam como histórico | Usa `realtimeInput.text` (como no guia oficial) |
| 502 no token sem explicação (corpo do erro do Google descartado) | `/session` devolve status e corpo reais do Google (sem vazar a chave); tenta os dois formatos de corpo documentados |
| Sem alternativa se o token efêmero falhar | `LIVE_TRANSPORT=proxy`: relay WebSocket no backend com a chave permanente |
| Configuração duplicada (prompt/modelo no app e no backend) | O backend monta o `setup` completo; o app só o repassa. Mudar prompt/modelo/voz não exige recompilar |
| Transcrição salva fragmento por fragmento | `TranscriptBuffer` junta os fragmentos por turno (`ALUNO:` / `INTERLOCUTOR:`) |
| Eco do alto-falante interrompendo o agente | Fonte `VOICE_COMMUNICATION`, AEC/NS/AGC, modo de comunicação e roteamento (fone ou alto-falante) |
| Avaliação via Interactions API com header de revisão (frágil) | `generateContent` + Files API, aguardando o arquivo ficar `ACTIVE` |
| Backend em um arquivo único, CORS aberto, sem testes | Módulos (`config`, `prompts`, `live`, `evaluation`, `scoring`), sem CORS, `APP_KEY` opcional, 32 testes |
| `MainActivity` monolítica | `ConversationActivity` (só UI) → `ConversationViewModel` → `ConversationSession` (ciclo de vida) → `LiveSocket`/`MicCapture`/`SpeakerPlayer`/`BackendClient` |

Estrutura Android: `ui/` (telas), `session/` (orquestração e transcrição), `live/` (protocolo e socket),
`audio/` (mic, alto-falante, WAV, roteamento), `data/` (backend e modelos).

## 4. Problemas comuns

| Sintoma | O que fazer |
|---|---|
| "Não consegui falar com o servidor" | Backend rodando? `api.base.url` correto? Mesma rede? Firewall? |
| Erro `token_failed` com status do Gemini | Rode `python diagnose.py`; se falhar só o token, use `LIVE_TRANSPORT=proxy` |
| Fica em "Conectando…" e depois dá erro com código/motivo | O motivo vem do Gemini (ex.: modelo inexistente): ajuste `GEMINI_LIVE_MODEL` no `.env` |
| O agente se interrompe sozinho | Use fones; verifique o volume |
| Avaliação falha com HTTP 503 ("sobrecarregado") | Temporário no Google. O backend já tenta `GEMINI_EVALUATION_FALLBACK_MODELS`; se todos falharem, aguarde e toque em "Tentar avaliação novamente" (a gravação é mantida) |
| O agente não entende minha fala / me corta | Aumente `LIVE_VAD_SILENCE_MS` no `.env` (pausas longas); ligue `DEBUG_SAVE_AUDIO_DIR` e ouça o .wav salvo para ver se o microfone captou bem; `AppConfig.MIC_NOISE_SUPPRESSION` liga/desliga o filtro de ruído do aparelho |
| A conversa encerra ao trocar de app | Esperado: sem serviço em primeiro plano o Android corta o microfone |

## 5. Testes

```bash
cd backend && pip install -r requirements-dev.txt && pytest          # backend (32 testes)
./gradlew testDebugUnitTest                                          # protocolo, transcrição, WAV (12 testes)
```

## 6. Limitações conhecidas

- Sem foreground service: a conversa não continua com o app em segundo plano.
- Estimativa educacional; não substitui a avaliação oficial do Inep. Sem Elemento Provocador oficial nem vídeo.
- Tokens efêmeros não travam modelo/configuração nesta versão (valem 40 min, 1 sessão nova).
- Backend sem autenticação por usuário nem limite de uso (`APP_KEY` é só um segredo compartilhado).
