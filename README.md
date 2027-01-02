# TV LDZ

Launcher personalizado para Google TV e Android TV, mantido por LuDeZam. O projeto foi inspirado no [Free My TV de simbasjungles](https://github.com/simbasjungles/free-my-tv); não é afiliado aos mantenedores originais. Os créditos e a licença original estão em [`LICENSE`](LICENSE).

**Versão do código: 2.5.0** · pacote final `br.com.ldz.tvldz`.

## Baixar e instalar

Baixe **`TV-LDZ.apk`** na [release mais recente](https://github.com/ludezam/TV-LDZ/releases/latest). Para instalar diretamente na TV com o Downloader, abra o app, digite o código **6554939**, baixe `TV-LDZ.apk` e confirme a instalação.

### Compatibilidade de instalações anteriores

A versão 2.3.7 mantém o pacote final `br.com.ldz.tvldz` e a assinatura da 2.3.4. Instalações do pacote final podem atualizar diretamente. A variante de transição para o pacote antigo `io.freemytv` foi distribuída na release 2.3.1; a importação de dados não aparece mais nos ajustes da versão 2.3.2.
## Recursos

- Home personalizável com fundos locais, clima e horário, fotos do Controle LDZ e paisagens online; fallback local durante carregamentos e renovação diária do catálogo.
- Tela de descanso com relógio, data e clima no mesmo layout em todos os fundos; alterna paisagens locais em cada intervalo enquanto imagens online carregam e evita repetição visual consecutiva.
- Opções de aparência e perfil **TV LDZ Fast**.
- Dois acionamentos rápidos de Home solicitam a limpeza de memória pelo ADB interno. O TV LDZ preserva seus processos, a tela inicial e componentes protegidos da TV. A limpeza fecha apps de usuário em execução e apps de streaming conhecidos, podendo interromper a reprodução. É necessário que a depuração da TV esteja disponível e autorizada.
- Segure Home por 1 segundo para abrir o carrossel azul-marinho de apps recentes. Use esquerda e direita para navegar e OK para reabrir o app. A lista usa o ADB interno e inclui tarefas recentes que o Android pode ter encerrado em segundo plano. Os cartões usam as artes fornecidas pelos apps. Em TCL com Android 11, o filtro de teclas permanece desligado por incompatibilidade. Use o botão **Apps recentes** em **Ajustes → Início → Botões do Topo** nesses aparelhos.
- O **Guia rápido** aparece abaixo de **Outros Apps** nos Ajustes e mostra exemplos ilustrados de navegação e personalização.
- Em **Ajustes → Início → Botões do Topo**, é possível adicionar ou remover **Proteção da TV** quando o app de limpeza da TCL ou Philco está instalado e pode ser aberto.
- Ajustes por categorias, widgets de métricas locais de RAM, armazenamento e CPU, e cards para baixar apps LDZ separados.
- Atualizações verificadas pelo `update.json` público, com tamanho, SHA-256, identificador do pacote e confirmação final do Android.

## Demo e capturas

**[Abrir o demo interativo 16:9](https://ludezam.github.io/TV-LDZ/demo.html)**. No celular, vire o aparelho para a horizontal. A demo simula a interface no navegador; não se conecta à TV nem instala apps.

<table>
  <tr><td align="center"><strong>Tela inicial</strong><br><img src="docs/screenshots/home.png" width="420" alt="Home do TV LDZ"></td><td align="center"><strong>Ajustes</strong><br><img src="docs/screenshots/ajustes-tela-inicial.png" width="420" alt="Ajustes do TV LDZ"></td></tr>
  <tr><td align="center"><strong>Aparência</strong><br><img src="docs/screenshots/categoria-aparencia.png" width="420" alt="Opções de aparência"></td><td align="center"><strong>Tela de descanso</strong><br><img src="docs/screenshots/tela-descanso.png" width="420" alt="Tela de descanso"></td></tr>
  <tr><td align="center"><strong>Outros Apps</strong><br><img src="docs/screenshots/outros-apps.png" width="420" alt="Downloads de apps LDZ"></td><td align="center"><strong>Mais informações</strong><br><img src="docs/screenshots/mais-informacoes.png" width="420" alt="Métricas do app"></td></tr>
</table>

## Código-fonte e compilação

`app/` contém o pacote final `br.com.ldz.tvldz`; `transition/app/` contém a variante de migração `io.freemytv`. Use `./build.sh --release` para gerar o APK público com os fundos personalizados habilitados. Os scripts `build.sh` compilam sem Gradle usando JDK 17 e Android SDK (API 34 e build-tools 34+). O build final exige `TVLDZ_KEYSTORE` e `TVLDZ_KEYSTORE_PASS`; o build de transição exige `FREEMYTV_KEYSTORE` e `FREEMYTV_KEYSTORE_PASS`. As chaves ficam fora do repositório e não há senha padrão embutida nos scripts. Veja [`docs/migration-2.3.1.md`](docs/migration-2.3.1.md) e [`docs/update-manifests.md`](docs/update-manifests.md).

Para validar a compilação, os catálogos e os testes do Android TV sem credenciais de publicação, execute `bash tools/check.sh`. O APK sem assinatura fica no caminho `out/verify.*/aligned.apk` informado pelo script. O arquivo `config.properties` é opcional. Quando ele não existe, o app usa o fuso horário da TV para estimar a cidade. O APK assinado de distribuição é gerado em `out/build.*/TV-LDZ.apk`.

O manifesto `update.json` na raiz publica a versão do pacote final. Ele deve ser sincronizado com cada release; os cards de Controle LDZ, Quadro LDZ e Tempo LDZ consultam os manifestos dos respectivos projetos. Os APKs são distribuídos separadamente.

## Créditos

- [Free My TV, por simbasjungles](https://github.com/simbasjungles/free-my-tv) — inspiração e código original sob MIT.
- Paisagens, ilustrações do clima e identidade visual: criadas com IA pelo autor desta versão.
- Fontes e ícones de terceiros: veja [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
- Apps separados: [Controle LDZ](https://github.com/ludezam/Controle-LDZ), [Quadro LDZ](https://github.com/ludezam/Quadro-LDZ) e [Tempo LDZ](https://github.com/ludezam/tempoLDZ).
