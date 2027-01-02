## 2.5.0

- Acrescenta o tema Branco com texto escuro, preserva a foto de fundo e melhora o contraste da previsão na tela inicial. Azul LDZ segue como padrão entre as nove opções de cor.
- Aplica as miniaturas maiores nos dois seletores de fundo e carrega fotos em segundo plano.
- Permite continuar com as setas laterais na linha seguinte das grades. Melhora a leitura dos apps recentes pelo TalkBack.
- Atualiza o ícone de Wi-Fi na tela inicial. O teste de velocidade ganha tela própria com botão Voltar e separa as medições de download e upload.
- Ajusta o relógio do timer, as preferências compartilhadas e as atualizações de apps.
- Remove as cotações e o código de migração do APK atual. Atualiza a validação do Android TV e a preparação dos APKs.

## 2.4.9

- Corrige falhas no teste de velocidade com transferências menores e novas tentativas.
- Preserva a medição de download quando o upload está indisponível.

## 2.4.8

- Adiciona o teste de velocidade em Ajustes → Sistema → Mais informações, com download, upload e latência.
- Permite iniciar, cancelar e repetir o teste pela TV.

## 2.4.7

- Usa um banner próprio do YouTube na prateleira, nos apps recentes e na arte de reprodução.

## 2.4.6

- Simplifica os Ajustes do Início e reúne as instruções de navegação no rodapé.
- Move Temperatura para Clima, revisa os ícones das opções e inclui uma prévia do Guia rápido.
- Atualiza o fundo dos apps recentes com o visual Vidro profundo e amplia o cartão em foco em 15%.
- Mostra apenas o nome do app selecionado abaixo do carrossel.

## 2.4.3

- Mantém os processos vinculados ao serviço do controle em TCL com Android 9 para evitar a parada pelo AppClean.
- Reagenda a recuperação do serviço ao voltar à tela inicial.

## 2.4.2

- Reforça a recuperação do serviço do controle após atualizações e a abertura do carrossel ao soltar Home.
- Mostra até cinco apps recentes distintos e reutiliza a última lista enquanto consulta o Android.
- Pré-renderiza o fundo e prepara os ícones e banners em segundo plano para suavizar a navegação.
- Reorganiza o Guia rápido com progresso por etapas, exemplos em perspectiva e transições curtas.

## 2.4.1
- Atualiza o ícone de Apps recentes e escurece o fundo do carrossel.
- Ajusta o pressionamento de Home para 1 segundo.
- Inclui ilustrações dos controles e das telas no Guia rápido.

## 2.4.0
- Corrige a retomada dos apps no seletor da TCL usando os atalhos públicos de cada app.

## 2.3.9
- Adiciona carrossel azul de apps recentes com perspectiva, foco e navegação pelo controle.
- Reestabelece a captura do Home a cada novo acionamento e mantém a limpeza por dois cliques.
- Atualiza a lista ao abrir novamente o seletor.
- Inclui Guia rápido nos Ajustes com exemplos práticos de uso.

## 2.3.8
- Adiciona a seleção de tarefas recentes pelo botão Apps recentes e, onde o filtro de teclas é compatível, ao segurar Home.
- Preserva a limpeza de memória com dois acionamentos rápidos de Home.

## 2.3.7
- Corrige o perfil do APK público para exibir os fundos personalizados na tela inicial e no descanso.
- Mantém a limpeza pelo Home e a Proteção da TV. Valida os fundos empacotados no build de release.

## 2.3.6
- Adiciona limpeza de memória ao pressionar Home duas vezes rapidamente, usando o ADB autorizado e preservando componentes protegidos.
- Permite adicionar ou remover a Proteção da TV nos botões do topo quando o app do fabricante está disponível.

## 2.3.5
- Alterna para uma nova paisagem local em cada intervalo da tela de descanso, mesmo se a busca online falhar.
- Evita repetir imagens visualmente iguais quando o catálogo traz cópias com títulos diferentes.
- Mantém a imagem online quando disponível e preserva o relógio, a data e o clima no layout atual.

## 2.3.4
- Mantém o mesmo relógio ampliado, data e clima em todos os fundos da tela de descanso.
- Exibe uma paisagem local imediatamente em “Alternar paisagens”, enquanto a primeira imagem online carrega; mantém o fundo local se a busca falhar.

## 2.3.3
- Aumenta 1,5× o relógio, a data e as informações do clima na tela de descanso.
- Divide o clima em condição atual na primeira linha e máxima/mínima na linha seguinte.
- Atualiza a arte do card Tempo LDZ para o banner atual do projeto.

## 2.3.2
- Adds a long-press app menu in All Apps for pinning/unpinning, Android app information, and uninstall.
- Keeps the shelf menu's existing actions; colors Unpin in dark orange and Uninstall in red.
- Removes the settings import/transfer entry from System.

## 2.3.1
- Introduces the final Android package `br.com.ldz.tvldz` alongside a separately signed transition APK for migrating settings from `io.freemytv`.
- Updates public updater metadata to point at the final package and documents the migration workflow.
## 2.2.22
- Reduz o tamanho do APK convertendo fundos, ícones e artes dos cards para WebP qualidade 90, mantendo as dimensões.
- Mantém os originais preservados localmente durante a avaliação visual.

## 2.2.21
- Fix catalog refresh order so new Wikimedia filters can clear an old download cooldown.
- Refine photo-only searches and metadata/color checks for text and monochrome results.

## 2.2.20
- Refine Wikimedia landscape selection: search specifically for photographs and filter text-related metadata, artwork and monochrome images more strictly.
- Continue requesting 1920px thumbnails and display the bundled background during online loading.

## 2.2.19
- Remove NASA from online wallpaper rotation and use stricter Wikimedia Commons filters for text-bearing metadata and monochrome imagery.
- Prefer Commons 1920px thumbnails and keep the bundled background visible while a download is pending.

## 2.2.18
- Removes Openverse and NASA as image providers; searches Wikimedia Commons only for landscapes and space photos under CC0/public-domain licenses.
- Expands targeted searches and filters descriptions for people, text, maps, labels, diagrams and black-and-white terms; rejects nearly monochrome pixel data.
- Shows a bundled image immediately while online content downloads, then replaces it when ready. Clears obsolete provider images and normalizes accepted downloads to 1920×1080.

## 2.2.17
- Displays a bundled landscape immediately while an online rotating image loads, then replaces it when the download is ready.
- Replaces Openverse with Wikimedia Commons and NASA as image sources; accepted online photos are cached at exactly 1920×1080.

## 2.2.16
- Remove Openverse as an online image source. Fetch public-domain/CC0 landscape originals from Wikimedia Commons and space imagery from NASA Images API.
- Validate downloaded file dimensions, reject thumbnails and crop accepted photos to 1920×1080 before caching. Keep the rotation schedule, bounded cache, prefetch, diagnostic logs and offline bundled fallback.

## 2.2.0

- Added restricted Control LDZ integration for TV wallpaper, blur, screensaver background, and personal photo import.

# Histórico de versões

## 2.2.15
- Requests the Openverse uncompressed full-size image endpoint; rejects falsely labelled low-resolution files, tries other catalog entries and normalizes saved images to 1920×1080.

## 2.2.14
- Adds diagnostic logs to the home wallpaper route, Openverse searches, filters, downloads, cache, and fallback.
- Limits retries after an empty or failed catalog search to once every 15 minutes.

## 2.2.13
- Alternar paisagens oferece intervalos de 5 min, 30 min, 1 h e 4 h, aplicados na home e na tela de descanso.
- Busca paisagens e astrofotografia horizontal em alta resolução no Openverse, limitando a seleção a fotografias CC0/domínio público e excluindo termos associados a cenas carregadas.
- Mantém catálogo e imagens em cache local, pré-carrega a próxima paisagem e usa as imagens incluídas no app quando não há conexão ou a busca falha.

## 2.2.11
- Em Aparência, permite escolher Fotos enviadas pelo Controle LDZ usando o próprio controle remoto da TV, além da seleção no celular.
- Adiciona Alternar paisagens para o fundo inicial e para a tela de descanso.
- Reforça a sombra localizada das informações do descanso e ajusta data e clima para acompanhar a largura da hora.

## 2.2.9
- Reposiciona hora, data e clima da tela de descanso no canto inferior esquerdo, reduzindo o tamanho pela metade e reforçando a sombra localizada para melhorar a leitura.
- Atualiza o certificado fixado do Tempo LDZ para corresponder ao APK público estável 1.5.0 no GitHub.

## 2.2.8
- Refina a navegação e a apresentação do modo Fast: fundo preto sem imagem, animações desativadas e estado ativo identificado corretamente.
- Ajusta o retorno à home ao abrir opções de conexão, preserva o contraste dos textos da tela inicial e remove o oval em torno da TV na marca dos Ajustes.
- Simplifica e alinha as colunas de Mais informações.
- Adiciona a categoria **Outros Apps**, com cards para baixar as versões estáveis mais recentes de Controle LDZ, Quadro LDZ e Tempo LDZ nos respectivos repositórios.
- Verifica tamanho, SHA-256, identificador do pacote e assinatura antes de entregar a instalação ao Android; o Android solicita confirmação do usuário.
- Preserva o atualizador do TV LDZ direcionado a `ludezam/TV-LDZ`, com `TV-LDZ.apk` como nome preferido e `FreeMyTV-LDZ.apk` como alternativa de transição.
- O repositório Tempo LDZ ainda não tinha uma release pública com APK durante a preparação desta versão; a categoria informa a indisponibilidade até que seja publicada.

## 2.2.6
- O atualizador prefere TV-LDZ.apk e aceita FreeMyTV-LDZ.apk como alternativa; a release de transição fornece cópias idênticas com ambos os nomes.
- Corrige a escolha de dia/noite do fundo da home usando o horário atual e os eventos solares salvos.
- Reorganiza Mais informações em duas seções visíveis, com explicações e indicação de falta de medição; corrige launchMs para milissegundos e retira da tela o histórico e a memória da home.
- Renomeia a opção de Sistema para Atualizações via GitHub.


## 2.2.5
- Restaura a configuração personalizada que ficou desativada na 2.2.4; as telas e os ajustes voltam a corresponder à 2.2.3, incluindo imagens, nitidez e tela de descanso.
- Única mudança funcional do TV LDZ em relação à 2.2.3: o atualizador consulta os nomes TV-LDZ e FreeMyTV-LDZ do repositório.
- O Controle LDZ permanece integrado por rede e seu APK 1.5.1 continua separado e opcional.

## 2.2.4
- Consulta primeiro o repositório `TV-LDZ` e tenta o nome antigo `FreeMyTV-LDZ` se o endpoint atual falhar.
- Mantém as mudanças da 2.2.3: grupos de Entradas e Atalhos centralizados, categoria Som e idioma em Sistema.
- Publica o APK do Controle LDZ 1.5.1 como download separado e opcional na release, compatível com a ponte de personalização do TV LDZ.

## 2.2.3
- Centraliza horizontalmente os grupos de Entradas e Atalhos da home, independente da quantidade de ícones.
- Adiciona categoria Som com volume, som de navegação e atalho para ajustes de som do Android.
- Move Idioma para Sistema, logo abaixo de Atualizações; troca “Open” por “Abrir” nos menus internos da Tela inicial.

## 2.1
- Adiciona o perfil **TV LDZ Fast**, mantendo as preferências de clima, fundo, tema e nitidez/desfoque; simplifica transparências, sombras e animações da home.
- Registra tempo até o primeiro quadro, duração média dos quadros, quadros acima do orçamento, memória livre e memória usada pela home para comparar os perfis.
- Remove o cliente, a configuração e a tela de chave do TMDB; mantém relógio, clima e fundo selecionado.
- Ajusta a TV vetorial do painel lateral dos Ajustes para proporção 16:9.

## 2.0.5
- Direciona o atualizador integrado para as releases do repositório renomeado `ludezam/TV-LDZ`.
- Mantém as configurações de fundo restauradas e o painel lateral de vidro da versão 2.0.4.

## 2.0.4
- Restaura as opções de fundo da Tela inicial, da Tela de descanso e de nitidez, ausentes na 2.0.3 por uma configuração de compilação incorreta.
- Mantém o novo painel lateral de vidro dos Ajustes.

## 2.0.3
- Redesenha o painel lateral dos Ajustes como uma superfície contínua de vidro azul, com curvas, reflexos e TV vetorial com estrelas.
- Mantém os textos e a navegação do menu como elementos nativos da interface.

## 2.0.2
- Arte azul do TV LDZ preenchendo o próprio card em “Todos os apps”.
- Fundo azul da identidade em toda a coluna de marca dos Ajustes e ícone maior, acima dos textos.

## 2.0.1
- O ícone TV LDZ aparece em Todos os apps e na marca lateral dos Ajustes.
- Relógio da home sem placa retangular; hora, data e clima usam sombra suave no texto.
- Corrigido o fluxo de desinstalação dos apps fixados na prateleira.
- Verificado o ciclo de atualização: não há recriação periódica da home.

## 1.5.5
- Corrige a atualização manual em TVs TCL: a checagem e o início da instalação agora rodam enquanto a tela de ajustes está aberta, sem depender da permissão proprietária de início automático.
- O ícone de Wi-Fi passa a observar redes Wi-Fi diretamente, mesmo quando Ethernet ou VPN é a rota principal, e redesenha as três ondas como arcos distintos.
- A versão mostrada sob “FreeMyTV LDZ” agora vem do pacote realmente instalado.
- Atualiza as capturas do README com telas reais da versão 1.5.5, incluindo os dois seletores de fundo.

## 1.5.4
- Remove do menu as opções e informações sobre TMDB e limpa qualquer chave TMDB salva por versões anteriores.
- Limpa também o cache local das recomendações antigas.
- Ajusta o ícone de Wi-Fi da tela inicial para mostrar conexão em branco e desconexão em cinza, com ondas mais nítidas e contorno de contraste.

## 1.5.3
- Direciona o menu Atualizações para as releases do FreeMyTV LDZ.
- Valida os APKs com a chave de distribuição LDZ e prepara a instalação de atualizações futuras pelo menu.

## 1.5.2
- Corrige as faixas no topo do fundo nítido, aplicando o ajuste de luminosidade na resolução correta.

## 1.5.1
- Adiciona em Aparência uma opção para alternar o fundo inicial entre desfocado e nítido em tela cheia.
- Mantém o modo desfocado como padrão; a escolha é independente do fundo da tela de descanso.

## 1.5

- Reorganiza as abas em Tela inicial, Aparência, Clima e Sistema.
- Remove Destaques e opções relacionadas, Widget tocando agora, Minhas fotos e o desenho decorativo de Wi‑Fi.
- Mantém somente o relógio no topo da tela inicial.
- Preserva as preferências antigas sem apagar as fotos guardadas no aparelho.
