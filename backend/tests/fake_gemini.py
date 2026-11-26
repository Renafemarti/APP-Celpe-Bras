from __future__ import annotations

import asyncio
import json
import threading

import httpx
import websockets


class FakeHttp:
    def __init__(self, token_behavior="ok"):
        self.token_behavior = token_behavior
        self.requests: list[httpx.Request] = []
        self.deleted = False
        self.polls = 0
        self.overloaded_models: set[str] = set()
        self.missing_models: set[str] = set()

    def handler(self, request: httpx.Request) -> httpx.Response:
        self.requests.append(request)
        path = request.url.path
        if path == "/v1beta/auth_tokens":
            body = json.loads(request.content)
            if self.token_behavior == "ok":
                return httpx.Response(200, json={"name": "auth_tokens/abc123"})
            if self.token_behavior == "needs_envelope":
                if "authToken" in body:
                    return httpx.Response(200, json={"name": "auth_tokens/wrapped"})
                return httpx.Response(400, json={"error": {"message": "Unknown name uses"}})
            if self.token_behavior == "forbidden":
                return httpx.Response(403, text='{"error":{"message":"API key SEGREDO not allowed"}}')
        if path == "/upload/v1beta/files":
            return httpx.Response(200, headers={"x-goog-upload-url": "https://upload.test/session1"})
        if request.url.host == "upload.test":
            return httpx.Response(200, json={"file": {"name": "files/f1", "uri": "https://files/f1", "mimeType": "audio/wav", "state": "PROCESSING"}})
        if path == "/v1beta/files/f1" and request.method == "GET":
            self.polls += 1
            return httpx.Response(200, json={"name": "files/f1", "uri": "https://files/f1", "mimeType": "audio/wav", "state": "ACTIVE"})
        if path == "/v1beta/files/f1" and request.method == "DELETE":
            self.deleted = True
            return httpx.Response(200, json={})
        if path.endswith(":generateContent"):
            model = path.rsplit("/", 1)[-1].split(":")[0]
            if model in self.overloaded_models:
                return httpx.Response(503, json={"error": {"code": 503, "message": "The model is overloaded.", "status": "UNAVAILABLE"}})
            if model in self.missing_models:
                return httpx.Response(404, json={"error": {"code": 404, "message": "model not found"}})
            report = {
                "tema": "Trabalho",
                "itens": [{"nome": n, "nota": 4, "evidencias": ["trecho"], "justificativa": "j"} for n in [
                    "Compreensão oral", "Competência interacional", "Fluência", "Adequação lexical", "Adequação gramatical", "Pronúncia"]],
                "nota_holistica": 4,
                "justificativa_holistica": "boa",
                "feedback": {"pontos_fortes": ["a"], "pontos_a_melhorar": ["b"], "sugestoes_estudo": ["c"]},
                "limitacoes": [], "confianca": "Média",
            }
            return httpx.Response(200, json={"candidates": [{"content": {"parts": [{"text": json.dumps(report)}]}}]})
        return httpx.Response(404, json={"error": "rota inesperada " + path})

    def client(self) -> httpx.Client:
        return httpx.Client(transport=httpx.MockTransport(self.handler))


class FakeLiveServer:

    def __init__(self):
        self.received: list[str] = []
        self.port = 0
        self._loop = asyncio.new_event_loop()
        self._started = threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)
        self.last_path = ""

    async def _handle(self, ws):
        self.last_path = ws.request.path
        async for message in ws:
            text = message.decode() if isinstance(message, bytes) else message
            self.received.append(text)
            data = json.loads(text)
            if "setup" in data:
                await ws.send(json.dumps({"setupComplete": {}}).encode())
            elif "realtimeInput" in data and "text" in data["realtimeInput"]:
                await ws.send(json.dumps({"serverContent": {"outputTranscription": {"text": "Olá!"}}}).encode())
                await ws.send(json.dumps({"serverContent": {"modelTurn": {"parts": [{"inlineData": {"mimeType": "audio/pcm;rate=24000", "data": "AAAAAAAAAAAA"}}]}}}).encode())
                await ws.send(json.dumps({"serverContent": {"turnComplete": True}}).encode())

    def _run(self):
        asyncio.set_event_loop(self._loop)

        async def main():
            async with websockets.serve(self._handle, "127.0.0.1", 0) as server:
                self.port = server.sockets[0].getsockname()[1]
                self._stop_future = asyncio.get_running_loop().create_future()
                self._started.set()
                await self._stop_future

        try:
            self._loop.run_until_complete(main())
        except Exception:
            pass

    def start(self):
        self._thread.start()
        assert self._started.wait(5)
        return self

    def stop(self):
        self._loop.call_soon_threadsafe(lambda: self._stop_future.done() or self._stop_future.set_result(None))
        self._thread.join(timeout=5)
