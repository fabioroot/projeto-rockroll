# Rastreio Antifurto

App Android pessoal **antifurto**: se o seu celular for roubado, ele envia a
**localização em tempo real** e tira **fotos da câmera frontal** (pra registrar
quem está com o aparelho), gravando tudo numa **planilha do Google** e salvando
as fotos no **Google Drive** — via um backend em **Google Apps Script**.

> Feito para o **seu próprio aparelho**. O serviço roda com uma **notificação
> fixa** (exigência do Android) — não é um app oculto de espionagem.

*Criado por Fabio Paes*

---

## Como funciona

```
[App Android]  --(localização + foto em JPEG, a cada X min)-->  [Apps Script Web App]
                                                                      |
                                                       +--------------+--------------+
                                                       |                             |
                                                 [Planilha Google]            [Pasta no Drive]
                                                 (lat, lng, mapa,              (fotos .jpg)
                                                  bateria, hora)
```

- Serviço em **primeiro plano** (sobrevive à tela desligada) com **wake lock**.
- **Religa sozinho** depois que o aparelho reinicia (ex: ladrão reinicia o celular).
- Cada envio tem link direto pro **Google Maps** e link pra **foto** no Drive.

---

## Parte 1 — Backend (Google Apps Script)

1. Acesse <https://script.google.com> → **Novo projeto**.
2. Apague o conteúdo e cole o arquivo [`backend/Codigo.gs`](backend/Codigo.gs).
3. No topo, troque `SECRET` por um segredo só seu (anote — vai no app também).
4. Menu **Executar** → rode a função **`setup`** → autorize o acesso.
   - Abra **Ver → Registros (logs)** e copie o `SHEET_ID` e o `FOLDER_ID`.
5. Cole esses dois IDs em `SHEET_ID` e `FOLDER_ID` no topo do script e salve.
6. **Implantar → Nova implantação → Tipo: App da Web**:
   - *Executar como:* **Eu**
   - *Quem tem acesso:* **Qualquer pessoa**
   - Clique **Implantar** e copie a **URL do app da Web** (termina em `/exec`).

Essa URL é o que o app vai usar.

---

## Parte 2 — Gerar o APK

Você pode compilar de **três** formas. Qualquer uma gera o mesmo app.

### Opção A — GitHub Actions (recomendado, sem instalar nada)
O projeto já vem com o workflow [`.github/workflows/build.yml`](.github/workflows/build.yml).
1. Suba este projeto para um repositório no GitHub.
2. A aba **Actions** compila sozinha a cada push.
3. Baixe o `app-debug.apk` em **Actions → run → Artifacts**, ou na aba **Releases**.

### Opção B — Android Studio
1. **File → Open** e selecione a pasta do projeto.
2. Aguarde o Gradle sincronizar (baixa as dependências).
3. **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. O APK sai em `app/build/outputs/apk/debug/app-debug.apk`.

### Opção C — Linha de comando
```bash
./gradlew assembleDebug
# APK em: app/build/outputs/apk/debug/app-debug.apk
```

---

## Parte 3 — Instalar e configurar no celular

1. Copie o `app-debug.apk` para o celular e instale
   (ative **"Instalar apps desconhecidos"** para o instalador que você usar).
2. Abra **Rastreio Antifurto** e preencha:
   - **URL do Web App** → a URL `/exec` do Apps Script.
   - **Nome do aparelho** → ex: *Meu Galaxy*.
   - **Segredo** → exatamente o mesmo `SECRET` do script.
   - **Intervalo** → minutos entre cada envio (ex: 5).
3. Toque **Salvar configuração** → **Conceder permissões**:
   - Localização: escolha **Permitir o tempo todo** (2º plano).
   - Câmera: **Permitir**.
   - Notificações: **Permitir**.
4. Toque **Testar envio agora** e confira a linha + foto na planilha.
5. Toque **Iniciar rastreamento**.

### Importante para não ser morto em segundo plano
- Em **Bateria**, marque o app como **sem restrição / não otimizar**.
- Alguns fabricantes (Xiaomi, Samsung, Motorola) têm "inicialização automática" —
  deixe habilitada para o app religar após reiniciar.

---

## Observações
- É um app para **monitorar o seu próprio aparelho**. A notificação fixa é
  obrigatória no Android moderno para serviços de localização/câmera.
- APK **debug**: ótimo para uso pessoal. Para distribuir, gere um **release
  assinado** com a sua própria keystore.
- Nenhum dado vai para terceiros — tudo cai na **sua** conta Google.

---

*Criado por Fabio Paes*
