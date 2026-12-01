# TV LDZ

Launcher personalizado para Google TV e Android TV, mantido por LuDeZam. O projeto foi inspirado no [Free My TV de simbasjungles](https://github.com/simbasjungles/free-my-tv); não é afiliado aos mantenedores originais. Os créditos e a licença original estão em [`LICENSE`](LICENSE).

**Versão atual: 2.3.1** · pacote final `br.com.ldz.tvldz`.

## Baixar e instalar

Baixe **`TV-LDZ.apk`** na [release mais recente](https://github.com/ludezam/TV-LDZ/releases/latest). Para instalar diretamente na TV com o Downloader, abra o app, digite o código **6554939**, baixe `TV-LDZ.apk` e confirme a instalação.

### Migração de versões antigas

A release 2.3.1 também inclui **`TV-LDZ-2.3.1-Transicao.apk`**, que mantém o pacote `io.freemytv` e sua assinatura legada apenas para exportar as configurações antigas:

1. Instale a variante de transição por cima do TV LDZ antigo.
2. Exporte as configurações para um ZIP e guarde-o fora da TV.
3. Instale `TV-LDZ.apk`, abra o app e importe o ZIP.
4. Confira as configurações e então, se quiser, desinstale o app antigo.

O pacote final e o antigo são apps Android distintos; não é possível atualizar diretamente de `io.freemytv` para `br.com.ldz.tvldz`. A variante de transição é temporária e não recebe atualizações pelo manifesto do pacote final. Uma instalação nova deve usar somente `TV-LDZ.apk`.

## Recursos

- Home personalizável com fundos locais, clima e horário, fotos do Controle LDZ e paisagens online; fallback local durante carregamentos e renovação diária do catálogo.
- Tela de descanso, opções de aparência e perfil **TV LDZ Fast**.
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

`app/` contém o pacote final `br.com.ldz.tvldz`; `transition/app/` contém a variante de migração `io.freemytv`. Os scripts `build.sh` compilam sem Gradle usando JDK 17 e Android SDK (API 34 e build-tools 34+). O build final exige `TVLDZ_KEYSTORE` e `TVLDZ_KEYSTORE_PASS`; o build de transição exige `FREEMYTV_KEYSTORE` e `FREEMYTV_KEYSTORE_PASS`. As chaves ficam fora do repositório e não há senha padrão embutida nos scripts. Veja [`docs/migration-2.3.1.md`](docs/migration-2.3.1.md) e [`docs/update-manifests.md`](docs/update-manifests.md).

O manifesto `update.json` na raiz publica a versão do pacote final. Ele deve ser sincronizado com cada release; os cards de Controle LDZ, Quadro LDZ e Tempo LDZ consultam os manifestos dos respectivos projetos. Os APKs são distribuídos separadamente.

## Créditos

- [Free My TV, por simbasjungles](https://github.com/simbasjungles/free-my-tv) — inspiração e código original sob MIT.
- Paisagens, ilustrações do clima e identidade visual: criadas com IA pelo autor desta versão.
- Fontes e ícones de terceiros: veja [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
- Apps separados: [Controle LDZ](https://github.com/ludezam/Controle-LDZ), [Quadro LDZ](https://github.com/ludezam/Quadro-LDZ) e [Tempo LDZ](https://github.com/ludezam/tempoLDZ).

