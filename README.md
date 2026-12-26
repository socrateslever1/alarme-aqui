# Alarme Aqui

<p align="center"><img src="docs/assets/alarme-aqui-icone.webp" alt="Ícone do Alarme Aqui" width="160"></p>

Alarme de chegada por localização para Android: escolha o destino no mapa, defina o raio e durma na viagem — o app alarma quando você estiver chegando. Feito para ônibus, trem e metrô, para descansar sem perder o ponto.

- Alarmes por localização com raio ajustável
- Seletor de destino no Google Maps e busca de lugares (Places)
- Monitoramento em segundo plano com serviço em primeiro plano
- Checagem de localização adaptativa: pouca longe, precisa perto do destino
- Alerta de chegada com vibração, toque opcional e tela cheia
- Toque ciente de fone de ouvido, para não incomodar os outros
- Agendamentos recorrentes, widget na tela inicial e atalhos do app
- Interface em português (pt-BR), inglês e chinês tradicional
- Sem anúncios (AdMob removido nesta cópia)
- Atualização automática: o app verifica as Releases do GitHub ao abrir,
  avisa antes de baixar, mostra o progresso e instala por cima sem
  desinstalar (também em Configurações > Sobre > Atualização do app)

Package: `com.socrateslever.alarmeaqui`

## Crédito e licença

Este projeto é uma cópia (sem fork) do **Geo Alarm**, de
[jimmy90109](https://github.com/jimmy90109/geo_alarm), com tradução para
português, novo nome/package e remoção do AdMob. Licença
[Apache 2.0](LICENSE), mantida do projeto original, com crédito ao autor.

## Privacidade

O app usa a permissão de localização para detectar a entrada na área do
alarme. O processamento é no aparelho; destinos, nomes, raios e agendamentos
não são enviados a servidor próprio. Google Maps Platform pode processar o
uso de mapa e busca conforme as políticas do Google.

## Como compilar

Pré-requisitos: JDK 17, Android SDK (compile/target 37, minSdk 31) e uma
chave do Google Maps Platform com **Maps SDK for Android** e **Places API**
ativados.

1. Copie `local.properties.example` para `local.properties` e preencha a
   sua chave (nunca commite a chave real):

   ```properties
   maps.apiKey=SUA_CHAVE_GOOGLE_MAPS_AQUI
   ```

   Sem chave o app compila, mas o mapa fica em branco e a busca de lugares
   não funciona.

   No CI/release, a chave vem do secret do GitHub `MAPS_API_KEY`
   (Settings > Secrets and variables > Actions) e é lida da variável de
   ambiente `MAPS_API_KEY` no build — nenhuma chave é commitada no repo.
   Restrinja a chave no Google Cloud ao package
   `com.socrateslever.alarmeaqui` + SHA-1 do certificado de assinatura.

2. Compile o debug:

   ```sh
   ./gradlew assembleDebug
   ```

### Assinatura de release

Copie `keystore.properties.example` para `keystore.properties` e preencha
caminho da keystore, alias e senhas localmente (arquivo ignorado pelo Git).
Sem isso, build de release assinado falha na validação — é esperado até a
keystore própria ser criada.

## Confiabilidade no Android

Alarmes por localização dependem de localização precisa e em segundo plano,
notificações, alarmes exatos e bateria sem restrição. Permita tudo quando o
app pedir; o comportamento pode variar por fabricante.
