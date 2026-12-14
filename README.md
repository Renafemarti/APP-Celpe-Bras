# Celpe-Bras App

Simulador da parte oral do Celpe-Bras: o estudante conversa por voz com uma IA (cerca de 20 minutos) e recebe notas, nível estimado e feedback.

- `app/`: app Android (Java 17)
- `backend/`: API em Python (FastAPI)
- `supabase/`: banco de dados (opcional)

## Requisitos

- Android Studio com JDK 17 ou 21
- Python 3.10+
- Chave da API do [Gemini](https://aistudio.google.com/apikey)
- Celular ou emulador com Android 8.0+ e microfone

## 1. Backend

```bash
git clone -b dev https://github.com/Renafemarti/APP-Celpe-Bras.git
cd APP-Celpe-Bras/backend
python -m venv .venv
.venv\Scripts\activate          # Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
copy .env.example .env          # Linux/macOS: cp .env.example .env
```

Preencha `GEMINI_API_KEY` no `.env` e inicie:

```bash
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## 2. App

1. Abra a raiz do projeto no Android Studio.
2. Copie `local.properties.example` para `local.properties` (se ele já existir, só acrescente as linhas).
3. Defina `api.base.url`:
   - Emulador: `http://10.0.2.2:8000`
   - Celular na mesma rede: `http://IP_DO_PC:8000`
4. Execute e permita o microfone.

Sem o Supabase, toque em **Continuar sem login**.

## 3. Login e histórico (opcional)

1. Crie um projeto no [Supabase](https://supabase.com) e execute `supabase/schema.sql` no SQL Editor.
2. Em Storage, crie um bucket privado chamado `conversas`.
3. No modelo de e-mail **Reset password**, inclua `{{ .Token }}`.
4. No `.env`: `SUPABASE_URL` e `SUPABASE_SERVICE_KEY`.
5. No `local.properties`: `supabase.url` e `supabase.anon.key`.

## Avaliação com Groq (opcional)

Sem a chave da Groq, a avaliação é feita pelo Gemini(mais lento. Para usar a avaliação rápida:

1. Crie uma chave em [console.groq.com](https://console.groq.com).
2. No `backend/.env`, preencha `GROQ_API_KEY` e reinicie o backend.
3. Instale o `ffmpeg` e deixe-o no PATH.

## Testes

```bash
cd backend
pip install -r requirements-dev.txt
python -m pytest
python diagnose.py    # testa a conexão com o Gemini
```

As demais opções do backend estão em [`backend/.env.example`](backend/.env.example).

> A nota é uma estimativa educacional, não oficial.
