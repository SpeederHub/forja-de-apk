# Forja de APK

Gerador de APK Android que roda **no próprio celular**, inspirado nos apps
"HTML to APK": transforma HTML/CSS/JS em aplicativo instalável, sem PC,
sem servidor e sem marca d'água.

## O que ele faz

- **Fontes de conteúdo:** URL de site, arquivo ZIP, arquivos HTML soltos,
  pasta inteira, código editado no aparelho (editor com desfazer/refazer,
  busca, trechos prontos e prévia ao vivo) e 6 modelos prontos
  (tarefas, calculadora, cronômetro, jogo da memória, notas, página pessoal).
- **Assistente em 12 etapas** (como nos apps de referência): 1) Info —
  nome, pacote, versão e ícone; 2) Conteúdo; 3) Tela — cores de tema/barras/
  fundo, opacidade e ícones das barras, orientação (incl. seguir o sistema),
  tela cheia, ocultar só a barra de status, modo escuro, barra de progresso,
  recorte da câmera, tela ligada; 4) Menus — nenhum, barra inferior ou
  lateral com itens editáveis; 5) WebView — puxar para atualizar, ocultar
  rolagem, zoom, links externos, voltar duas vezes, deslizar da borda,
  página offline, cache, tamanho do texto; 6) Permissões — 16 permissões
  selecionáveis, só as marcadas entram no APK, com opção de pedir na
  primeira abertura; 7) Anúncios — banner próprio com link; 8) Compras —
  botão externo de pagamento; 9) Notificações — `Forja.notify` e lembrete
  diário; 10) Avançado — User-Agent, CSS/JS injetados, domínios bloqueados,
  HTTP, backup, aceleração, ponte JS; 11) Saída — APK ou projeto Gradle
  (.zip) para AAB, código de versão automático, chave exportável/importável
  (.p12), certificado (.pem); 12) Resumo e gerar.
- **Sem tela de abertura:** o app gerado abre direto no conteúdo. A cor de
  fundo é detectada do HTML/CSS ao gerar (quando o projeto está no branco
  padrão) e segura a tela nessa cor até a página pintar — sem flash branco,
  sem logo, sem tempo mínimo.
- **Desempenho do app gerado:** conteúdo local servido com cache de verdade
  (URL com prefixo de versão + `immutable`, ETag/304 nas demais e Range
  para mídia), formatos já comprimidos (webp/png/mp3/…) sem recompressão
  no APK para leitura direta por mmap, dex e ícone sem compressão,
  arquivos de backup/lixo (.bak, .git, .DS_Store…) fora do APK com aviso
  no log, e geração em uma passada só por arquivo.
- **APK de verdade:** o conteúdo entra num template WebView enxuto, o
  manifesto binário é ajustado no aparelho (pacote, nome, versão, orientação,
  permissões selecionadas, backup/HTTP/aceleração), o ícone é trocado em
  todas as densidades e o APK sai **assinado com assinatura v2**. A chave
  padrão é exportável (.p12 com senha, backup/importação); a chave do
  AndroidKeyStore da v1 continua disponível na etapa 11.
- **Conteúdo local em origem https própria** (`https://forja.local`), como no
  Capacitor: `fetch()`, módulos ES, WebGL/GLB e `localStorage` funcionam.
  Servir de `file:///android_asset` (v1) quebrava o `fetch` de arquivos
  locais — apps gerados abriam e não funcionavam.
- **Depois de gerar:** instalar direto (com o fluxo de permissão do Android),
  compartilhar ou salvar onde quiser. Projetos ficam salvos em "Meus apps"
  para gerar novas versões instalando por cima (mesma chave, código de
  versão maior).

## Como funciona por dentro

```
app/      o gerador (interface, importação, editor, projetos)
  core/   núcleo em Java puro, sem Android:
          AxmlPatcher   edita o AndroidManifest.xml binário
          ZipApkWriter  escreve o ZIP do APK (STORED alinhado + DEFLATED)
          ApkSignerV2   assinatura APK Signature Scheme v2
          ApkGenerator  junta tudo: template + conteúdo + ícone + assinatura
runtime/  template WebView embutido em cada APK gerado
          (capa na cor de fundo até pintar, página de erro visível, seletor de arquivos, voltar)
test/     DesktopTest: gera um APK de prova com o mesmo núcleo
tools/    build.sh: aapt2 + javac + d8 + zipalign + apksigner (sem Gradle)
```

## Compilar

Requer JDK 17+, Android SDK (build-tools 35, platform android-35) e
Python 3 com Pillow (só para gerar os ícones na primeira vez):

```bash
bash tools/build.sh
# gera dist/forja-de-apk-v2.0.8.apk
```

A chave que assina a própria Forja fica em `.signing/` (fora do zip de
fontes). A chave que assina os APKs **gerados** é outra: por padrão é um
arquivo PKCS12 privado da Forja, exportável com senha para backup; o modo
AndroidKeyStore da v1 segue disponível para quem já gerou apps com ele.

## Limites honestos

- Apps gerados são WebView: ótimos para sites, jogos HTML5 e ferramentas;
  não têm acesso a APIs nativas além do que o navegador oferece
  (localStorage, mídia, vibração e seletor de arquivos funcionam).
- Conteúdo importado: sem limite fixo — cabe o que o espaço livre do
  celular aguentar (reserva de 100 MB para o sistema). Teto técnico do
  APK gerado: 4 GB.
- APK gerado é para instalação direta/compartilhamento; publicar na Play
  Store exigiria AAB e conta de desenvolvedor.
