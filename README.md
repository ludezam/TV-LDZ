# TV LDZ

**TV LDZ** é um launcher personalizado para Google TV e Android TV, inspirado no projeto [Free My TV de simbasjungles](https://github.com/simbasjungles/free-my-tv). Esta compilação é mantida separadamente por LuDeZam e não é afiliada, patrocinada ou endossada pelos mantenedores do projeto original.

> O nome deste projeto é TV LDZ. Free My TV é o projeto original que serviu de inspiração; os créditos e a licença do código original estão preservados nesta distribuição.

## Experimente no navegador

**[Abrir o demo interativo do TV LDZ](https://ludezam.github.io/TV-LDZ/demo.html)**

Explore a tela inicial, os Ajustes por categorias, as miniaturas de fundos, a tela de descanso, a prateleira, Entradas e Atalhos. O demo mantém a tela da TV em **16:9**; no celular, vire o aparelho para a posição horizontal. Use o controle na página, toque/clique ou as teclas **setas**, **Enter** e **Esc**. Segure um app da prateleira para abrir seu menu.

As preferências são salvas apenas no navegador. Horário e data acompanham o dispositivo; clima, aplicativos e ações do Android são simulados. O demo não se conecta à TV nem instala aplicativos.

O código está em [`demo.html`](demo.html) e reutiliza as imagens e a fonte de `app/assets`. Para abrir localmente, baixe o repositório completo e abra esse arquivo.

## Capturas de tela

Capturas reais da interface em uma TV TCL com Android TV. Para explorar a experiência interativa, abra a demonstração acima.

<table>
  <tr>
    <td align="center"><strong>Tela inicial</strong><br><img src="docs/screenshots/home.png" alt="Tela inicial do TV LDZ, com previsão do tempo, aplicativos e atalhos" width="420"></td>
    <td align="center"><strong>Ajustes · Tela inicial</strong><br><img src="docs/screenshots/ajustes-tela-inicial.png" alt="Categoria Tela inicial com escolhas de home, descanso, prateleira e botões" width="420"></td>
  </tr>
  <tr>
    <td align="center"><strong>Ajustes · Aparência</strong><br><img src="docs/screenshots/categoria-aparencia.png" alt="Categoria Aparência com modo de fundo, nitidez, fundo do descanso, temperatura e tema" width="420"></td>
    <td align="center"><strong>Tela de descanso</strong><br><img src="docs/screenshots/tela-descanso.png" alt="Tela de descanso com paisagem, hora, data e clima" width="420"></td>
  </tr>
  <tr>
    <td align="center"><strong>Ajustes · Som</strong><br><img src="docs/screenshots/ajustes-som.png" alt="Categoria Som com sons de navegação, volume e ajustes de som do Android" width="420"></td>
    <td align="center"><strong>Ajustes · Sistema</strong><br><img src="docs/screenshots/ajustes-sistema.png" alt="Categoria Sistema com atualizações via GitHub, idioma, timer, ajustes da TV e Mais informações" width="420"></td>
  </tr>
  <tr>
    <td align="center"><strong>Outros Apps</strong><br><img src="docs/screenshots/outros-apps.png" alt="Categoria Outros Apps com cards para Controle LDZ, Quadro LDZ e Tempo LDZ" width="420"></td>
    <td align="center"><strong>Mais informações</strong><br><img src="docs/screenshots/mais-informacoes.png" alt="Métricas de desempenho e fluidez da TV LDZ" width="420"></td>
  </tr>
</table>

## Opções de tela de fundo e de descanso

Você pode escolher os fundos da **Tela inicial** e da **Tela de descanso** de forma independente. As opções incluem paisagens embutidas, fotos enviadas pelo Controle LDZ e **Clima e horário**, que usa ilustrações de acordo com a previsão e o período do dia. No descanso, **Usar o fundo do Início** reaproveita a escolha da tela inicial.

Em **Alternar paisagens**, o app busca fotografias de paisagens e do espaço no Wikimedia Commons. Enquanto uma imagem carrega, ou se a rede falhar, ele usa as paisagens que já vêm no app. Na TV, o catálogo online é renovado a cada 24 horas e evita repetir as imagens do catálogo anterior. Se a rede falhar, imagens já disponíveis continuam sendo usadas. Na demo, a rotação usa apenas imagens locais.

## Baixar

- **Versão atual: 2.2.23.** Baixe o APK nos [Releases](https://github.com/ludezam/TV-LDZ/releases/latest). O Controle LDZ, Quadro LDZ e Tempo LDZ são aplicativos separados e também podem ser obtidos pela categoria **Outros Apps** nos Ajustes.
### Instalar direto na TV pelo Downloader

1. Abra o app **Downloader** na TV.
2. Digite o código **6554939** e confirme.
3. Na página que abrir, baixe o APK do TV LDZ e escolha **Instalar**. Se solicitado, permita instalações pelo Downloader nas configurações do Android.

- **Tempo LDZ:** [projeto, código e releases](https://github.com/ludezam/tempoLDZ), distribuído separadamente.
- **Quadro LDZ:** [projeto, instruções e releases](https://github.com/ludezam/Quadro-LDZ), distribuído separadamente.

O APK do TV LDZ contém apenas o launcher. Na categoria **Outros Apps**, cada card consulta o `update.json` público do próprio repositório, baixa o APK indicado e pede ao Android para confirmar a instalação. O download é validado por tamanho, SHA-256, identificador e assinatura do app. O atualizador do TV LDZ usa o manifesto público do repositório `TV-LDZ` com as mesmas verificações.

O **Controle LDZ** é instalado como aplicativo separado e pode ser baixado diretamente em **Ajustes → Outros Apps**; não é necessário enviar ou incluir seu APK junto com o TV LDZ. A ponte de personalização permite ajustar o fundo, a tela de descanso e selecionar fotos pela rede local. Veja o [repositório Controle LDZ](https://github.com/ludezam/Controle-LDZ) para detalhes.

### Manifests de atualização

O TV LDZ e os cards de Outros Apps consultam arquivos JSON públicos em `raw.githubusercontent.com`, em vez da API de releases do GitHub, cuja cota sem autenticação é compartilhada por endereço IP. Cada projeto mantém um `update.json` na raiz do branch principal e o atualiza junto com cada release, com versão, tag, nome do APK, tamanho, SHA-256 e identificador do pacote. Gere os valores com `tools/Write-UpdateManifest.ps1`; publique o arquivo no branch principal antes ou junto da release. Veja o [guia de manifestos](docs/update-manifests.md). Os cards consultam os manifestos de Controle LDZ, Quadro LDZ e Tempo LDZ em seus próprios repositórios.

## Versão atual: 2.2.23

- Troca a tabela comparativa em **Mais informações** por mostradores de RAM, armazenamento e uso de CPU do TV LDZ, atualizados enquanto a tela está aberta.
- Renova o catálogo online de paisagens a cada 24 horas sem repetir os IDs do catálogo anterior; mantém imagens locais como alternativa quando a rede falha.
- Reduz o APK para cerca de **9,5 MB** ao converter 53 imagens internas para WebP qualidade 90, sem alterar suas dimensões.
- Personaliza a tela inicial e a tela de descanso com paisagens, fotos enviadas pelo Controle LDZ, ilustrações de clima e alternância de paisagens online, com opções independentes e intervalos ajustáveis.
- Reúne Ajustes por categorias, o perfil **TV LDZ Fast**, controles de som e Wi-Fi e downloads opcionais dos apps LDZ.
- Mantém uma imagem local na tela enquanto uma paisagem online carrega; a seleção online prioriza fotografias de paisagens e espaço, sem textos ou imagens monocromáticas.

## Compatibilidade

O pacote usa o identificador Android `io.freemytv` e a assinatura LDZ para manter a compatibilidade das instalações TV LDZ. O projeto é inspirado no Free My TV original e mantido separadamente; os créditos e a licença do projeto original continuam incluídos.

## Instalar ou atualizar

O APK é destinado a TVs Android/Google TV. Com depuração ADB ativada e a TV e o computador na mesma rede:

```powershell
adb connect IP_DA_TV:5555
adb install -r "TV-LDZ.apk"
```

Na primeira instalação, selecione **TV LDZ** no menu de apps e escolha **TV LDZ** em **Tela inicial**. Se o Android perguntar, permita a depuração USB.

As versões LDZ são assinadas com uma chave privada de distribuição que não está neste repositório. Todas as futuras versões devem usar a mesma chave para que o Android aceite a atualização. Nunca envie o arquivo `.keystore` ou a chave privada ao GitHub.

## Compilar o código

O build Android usa JDK 17, Android SDK com `platforms;android-34` e `build-tools;34.0.0`. Em Bash, na raiz do repositório:

```bash
./build.sh --generic --custom
```

O comando cria um APK genérico personalizado em `TV-LDZ.apk`. Para publicar uma atualização pelo menu, anexe-o à release com esse nome e assine-o com a chave privada de distribuição LDZ. **Nunca envie arquivos `.keystore` ou chaves privadas ao GitHub.**

## Créditos e licenças

- **Free My TV**, de [simbasjungles](https://github.com/simbasjungles/free-my-tv): código sob MIT. O aviso e a licença originais estão em [`LICENSE`](LICENSE).
- **Paisagens, ilustrações do clima e identidade visual:** criadas com IA pelo autor desta versão para TV LDZ. Consulte [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) para os avisos de terceiros.
- **Inter:** licença SIL Open Font License 1.1 em `app/assets/fonts/OFL.txt`.
- **Material Symbols:** licença Apache 2.0 em `app/assets/symbols/LICENSE-material-symbols.txt`.

Veja também os projetos independentes [Tempo LDZ](https://github.com/ludezam/tempoLDZ) e [Quadro LDZ](https://github.com/ludezam/Quadro-LDZ).

## Projetos relacionados

- [FreeMyProjector LDZ](https://github.com/ludezam/FreeMyProjector-LDZ) — home personalizada para projetores Android.
- [Controle LDZ](https://github.com/ludezam/Controle-LDZ) — controle remoto local por Wi-Fi para Android TV e projetores Android.


