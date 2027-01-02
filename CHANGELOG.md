# Mudanças

O formato segue o [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/) e as versões seguem o [SemVer](https://semver.org/lang/pt-BR/).

## [Não publicado]

### Mudado

- "O que tem aqui?" agora mostra cartões grandes com ícones, mais fáceis de acertar de luva, no lugar da lista.
- Com o veículo parado, um toque no tipo já salva o ponto. Os radares pedem também o limite. Por 8 segundos, o painel oferece "Desfazer", que volta à escolha no mesmo lugar. Os pontos marcados em movimento continuam com a confirmação e o ajuste de posição.

## [0.12.2] - 2027-01-02

### Mudado

- Os textos do app agora servem para carro e moto. Antes de sair do lugar, o painel diz "Aguardando movimento", e não mais "Aguardando o carro andar".

### Corrigido

- "REDUZA PARA 60" podia aparecer ao lado da distância de uma lombada ou de outro radar mais perto. Agora o destaque, também na janelinha, é do radar que pede a redução, e o ponto mais perto fica na linha de baixo.
- Em "Sobre", com a letra do Android bem grande, "MapaRadar" quebrava no meio da palavra.

## [0.12.1] - 2027-01-01

### Corrigido

- Com o mapa do Brasil baixado, o painel podia dizer "DENTRO DO LIMITE" acima do limite, perto de um radar que o mapa mostra em outra via. Agora diz "CHEGANDO".
- Com várias lombadas antes de um radar já avisado, o painel não mostrava esse radar nem "REDUZA", mesmo com a sirene tocando.
- Cancelar o download de um mapa com a internet parada mostrava o erro "Não foi possível baixar".
- O app abria com um clarão cinza antes da tela preta.
- Um arquivo incompleto do MapaRadar trocava a base inteira sem perguntar. Agora, se ele tem bem menos pontos que a base em uso, o app pede confirmação.
- Com dois radares de limites diferentes logo à frente, a voz dizia "Reduza! Limite 40" e o painel, "REDUZA PARA 50". Agora o painel segue a voz.

## [0.12.0] - 2027-01-01

### Adicionado

- Radares publicados por 22 órgãos, como ANTT, DNIT, DERs e prefeituras, reunidos pelo projeto Pardal. Somam-se aos do OpenStreetMap, sem repetir o aviso do mesmo radar. Fontes em [docs/DADOS.md](docs/DADOS.md#radares-oficiais).
- Radares oficiais com sentido confirmado não avisam quem vem na pista contrária. Na dúvida, o app avisa.
- "Chance de chuva", em "Como avisar": com os alertas ligados, o painel mostra a chance de chuva agora e na próxima hora, no caminho que você está seguindo. Se ela for provável, a linha fica azul, e a voz avisa uma vez, sem bipe e nunca por cima de um radar. "Provável" é quando pelo menos dois de três centros de previsão dão 60% ou mais.
- A "Chance de chuva" começa desligada, porque envia a sua localização, arredondada para cerca de 1 km, ao Open-Meteo a cada 15 minutos. O resto do app continua sem enviar a localização a ninguém.
- "Mapa dos radares": o filtro "Postos", desligado ao abrir, mostra os postos de combustível do OpenStreetMap. O toque em um deles diz a marca ou o nome. Os postos não geram alerta.

### Mudado

- Com o mapa do Brasil baixado, os alertas também o usam. Um radar depois de uma curva é avisado com a mesma antecedência de uma reta. Um radar de via paralela ou da pista contrária, quando fica afastado da sua via, avisa sem mandar reduzir. Sem o mapa, os alertas funcionam como antes.

### Corrigido

- Se o GPS do celular mandasse a posição sem a velocidade ou o rumo, o app achava que o carro estava parado e não avisava de nada. Agora ele calcula os dois pelo caminho percorrido.
- Se o app de voz do Android congelasse, o GPS, os bipes e o painel paravam junto, sem aviso. Agora eles seguem, e o painel diz que a voz falta.
- A falta de GPS era dita uma vez só. Agora a voz repete a cada 5 minutos, enquanto durar, e manda desligar a economia de bateria se for o caso.

## [0.11.0] - 2027-01-01

### Adicionado

- "Mapa dos radares": mostra onde estão os radares, as lombadas e os pedágios, com filtro por tipo. O toque em um ponto diz o tipo, o limite e de qual base ele veio. É para usar com os alertas desligados.
- O mapa é baixado dentro do app, se você quiser: o do Brasil traz estradas, avenidas e cidades, e o de cada estado acrescenta as ruas. O tamanho aparece antes, e depois ele funciona sem internet. O app continua pequeno.

### Mudado

- "Verificar atualizações" agora consulta o GitHub e diz se há versão nova, com um botão para baixar. O lembrete de 60 dias faz a mesma verificação.
- O app passa a ter permissão de internet, usada só quando você pede. Os alertas continuam funcionando sem ela, e a sua localização não sai do aparelho.
- Quando a base não informa o limite de um radar, a voz diz "Confira o limite na placa", e o painel mostra "CONFIRA O LIMITE" com "?" na placa. Antes não diziam nada. Nesses radares, bipes fortes substituem a sirene, que tocava mesmo na velocidade certa.
- Onde há um radar para cada pista, como na Marginal Tietê, a voz dizia um limite atrás do outro. Agora é uma fala só: "Limite 90, 70 ou 60, conforme a pista". De longe, o painel também mostra todos, e a sirene só toca acima do maior.
- No primeiro sinal de GPS, a voz diz "Alertas ligados". Também serve para conferir se o som está saindo.
- Acima do limite, o painel diz "REDUZA PARA 60". "REDUZA 22 km/h" podia ser lido como "reduza a 22".

### Corrigido

- Na pista expressa, o app mandava reduzir para o limite do radar da pista ao lado. Agora, de perto, vale o radar da pista em que o carro está.
- Acima de 95 km/h, o aviso de um radar logo depois de uma curva saía em cima da hora.
- Com vários radares em sequência, a fala de um deles podia ser cortada pelo "Reduza" de outro ou sumir por ter esperado demais. Agora ela sai em seguida, sem a distância: "Radar fixo à frente. Limite 60".
- Se a voz do Android caísse ou demorasse a carregar, o app passava só a bipar até ser reiniciado. Agora ele tenta de novo a cada 30 s e repete a fala que faltou.
- Se o Android encerrasse o app no meio da viagem, só uma notificação avisava. Agora a voz também diz "Atenção! Os alertas foram interrompidos".
- Com o volume de mídia em zero e outro app na tela, nada avisava. Agora uma notificação avisa, e a janelinha mostra "Volume de mídia baixo".
- O aviso de perda do GPS podia se perder se outra fala estivesse em andamento. Agora ele espera a vez.
- Com o GPS impreciso (erro acima de 100 m), o painel dizia "Nada nos próximos 2 km", sem nenhum aviso. Agora ele mostra "GPS impreciso: sem alertas", e a voz avisa se isso durar.
- Antes de o carro andar, o painel também dizia "Nada nos próximos 2 km". Agora diz "Aguardando o carro andar".
- Com uma lombada antes do radar, o painel mostra "CHEGANDO" em vez de "DENTRO DO LIMITE".
- Abrir outro app antes de escolher o tipo perdia o ponto marcado com o carro parado. Agora ele fica para classificar depois.
- Em tela pequena, avisos como o de volume baixo escondiam a distância. Agora ficam abaixo dela.
- Sem sinal de GPS, a distância e a velocidade ficavam paradas na tela por 8 a 10 s. Agora são no máximo 5 s.
- Com a letra do Android grande, "Segure para parar" e o nome do ponto apareciam cortados no painel.

## [0.10.0] - 2026-12-31

### Adicionado

- O "+" do painel agora marca com o carro andando: um toque guarda posição, direção e hora e responde com um bipe, sem sair do painel. Parado, você diz o que era, corrige a posição de 10 em 10 metros ou descarta. O ponto não gera aviso até lá, e o app lembra ao encerrar os alertas se faltou algum.
- Depois de 60 dias na mesma versão, a tela inicial lembra que pode haver uma nova e abre a página de versões no navegador. Dá para dispensar, e o lembrete só volta 60 dias depois. O app continua sem acesso à internet.

### Mudado

- "Previsão de chuva" tenta a tela de clima do app Google antes de cair na busca do navegador.
- Sem sinal de GPS, o painel e a janelinha mostram um ícone em âmbar. Antes pareciam o aviso de "Nada nos próximos 2 km". Com o GPS desligado no aparelho, eles dizem isso em vez de "Procurando sinal de GPS…".
- As faixas do painel "CHEGANDO", "DENTRO DO LIMITE" e "REDUZA" ficam em maiúsculas. As duas primeiras trocam o fundo âmbar, que parecia um botão, por texto âmbar.
- Com a bateria restrita, a tela inicial mostra um aviso logo abaixo do botão Iniciar. A linha "Bateria" continua no menu.
- O botão "+" só fica apagado sem boa precisão do GPS, e ficou mais visível assim.
- O botão da tela inicial agora diz "INICIAR", em maiúsculas.

### Corrigido

- Tocar em INICIAR logo após parar podia não ligar os alertas, sem mensagem.

## [0.9.0] - 2026-12-31

### Adicionado

- O app já vem com mais de 10 mil radares, 94 mil lombadas e mil pontos de pedágio do OpenStreetMap (© colaboradores do OpenStreetMap, ODbL 1.0). Importar o MapaRadar soma as duas bases, e o mesmo radar nas duas gera um aviso só.
- Aviso curto para radares e lombadas em sequência: "Outro radar à frente".
- A tela inicial recomenda importar o MapaRadar, porque milhares de radares só existem lá.

### Corrigido

- O segundo de dois radares a até 80 m um do outro ficava sem bipe, sem "Reduza" e sem sirene. Agora os bipes seguem até o último.
- Com radares colados de limites diferentes, a sirene passa a usar o menor.

### Interno

- Leitura e junção das bases gastam menos memória temporária e processamento, porque agora são quase 150 mil pontos com o MapaRadar.

## [0.8.1] - 2026-12-29

### Corrigido

- Importar um arquivo de pontos com linhas repetidas duplicava os pontos.
- Uma falha ao gravar um ponto era informada como "já existe um ponto igual".

### Interno

- Testes da gravação dos pontos do usuário.
- O release só sai se os testes de tela passarem.
- Formatação conferida no CI com ktlint, e arquivos grandes divididos por tela.

## [0.8.0] - 2026-12-29

### Adicionado

- Atalho "Previsão de chuva" na tela inicial, para consultar antes de sair. Abre o app de clima do aparelho ou, se não houver, uma busca no Google. O Alerta Radar continua sem acesso à internet.

## [0.7.1] - 2026-12-29

### Corrigido

- A janelinha não abria em alguns aparelhos ao ir para a tela inicial por gesto.
- A janelinha continuava na tela depois de parar os alertas pela notificação. Agora ela fecha, e o app sai dos recentes.
- O botão "+" sumia sem explicação. Agora fica sempre no painel, apagado quando não dá para marcar, e o toque diz o motivo.
- Tocar várias vezes no "+" enfileirava avisos na tela.

### Mudado

- "Meus pontos" passou a se chamar "Meus pontos de alerta".
- Marcar um ponto pede confirmação, com o resumo, e o resultado também é falado.
- O botão das Configurações rápidas também desliga os alertas, com dois toques. O toque longo abre o app.

### Interno

- Testes automáticos de tela no Android 11, 16 e 17.

## [0.7.0] - 2026-12-29

### Adicionado

- Botão nas Configurações rápidas do Android, que inicia os alertas com um toque.
- Lembrete ao conectar o Bluetooth do carro ou do intercomunicador: uma notificação oferece iniciar os alertas.
- O CSV do MapaRadar pode ser aberto ou compartilhado direto com o app, que pede confirmação antes de trocar a base.

## [0.6.0] - 2026-12-29

### Adicionado

- Botão "+" no painel, com o veículo parado, para marcar lombadas, radares e outros pontos que a base não tem.
- Tela "Meus pontos": ver no mapa, remover, exportar e importar. Atualizar a base do MapaRadar não mexe neles.
- Base da comunidade, em `dados/comunidade.csv`, incluída em todas as instalações. Começa vazia e recebe pontos por pull request.

## [0.5.1] - 2026-12-29

### Mudado

- Os bipes progressivos só viram sirene acima do limite. Dentro dele, são discretos até o radar, e a sirene para assim que você reduz.
- "Testar som e voz" demonstra as duas situações.

## [0.5.0] - 2026-12-29

### Adicionado

- Distância do pico dos bipes progressivos ajustável: 50, 100, 150 ou 200 m antes do radar. O padrão é 100 m.
- Opção "Manter a tela acesa", ligada por padrão. Agora vale também para a janelinha.
- "Jeito de falar" (normal, animado ou enérgico) e troca entre as vozes instaladas no aparelho, com amostra na hora.

### Mudado

- Os bipes progressivos começam antes e chegam ao máximo antes do radar, e não em cima dele.
- Novos sons: cada etapa toca mais notas, até virar uma sirene de dois tons.
- A fala "Reduza" termina antes do pico dos bipes.
- Bipes progressivos ligados por padrão em novas instalações.

## [0.4.1] - 2026-12-28

### Mudado

- Passo a passo para baixar a base no MapaRadar: formato CSV e todos os tipos de alerta.
- Tela "Atualizar base", aberta pelo aviso de base antiga e pela tela Sobre.
- A importação avisa quais tipos de alerta faltam no arquivo.
- "Sem internet" saiu da tela inicial, onde parecia um erro de conexão, e virou uma frase na tela Sobre.
- O build pessoal aceita o arquivo com o nome original, `maparadar.csv.xls`.

## [0.4.0] - 2026-12-28

### Adicionado

- Bipes progressivos (opcional): mais rápidos e agudos conforme o radar se aproxima.
- Aviso na tela inicial quando a base tem mais de um mês, com atalho para o MapaRadar.
- Atalho para baixar a base na primeira abertura.

### Mudado

- Os releases trazem um único APK, sem base de pontos, para respeitar a licença do MapaRadar.

## [0.3.1] - 2026-12-28

### Corrigido

- Um erro ao avaliar uma posição não encerra mais o app; ele recomeça na posição seguinte.
- Iniciar e parar rapidamente não deixa mais conexões de voz presas na memória.
- A voz se reconecta se o sintetizador do aparelho cair durante o uso.
- Uma base importada ilegível não esconde mais a que veio no app.
- Importação recusa arquivos acima de 20 MB, que poderiam esgotar a memória.
- Falhas ao abrir o áudio, mudar o volume ou iniciar o serviço são tratadas.

### Segurança

- Actions do CI fixadas por commit e download do Gradle conferido por SHA-256.

## [0.3.0] - 2026-12-28

### Adicionado

- Visual novo, em preto e âmbar, para distrair menos à noite. Painel também com a tela deitada.
- Janelinha (picture-in-picture) sobre outros apps.
- Bipe curto ao chegar num radar dentro do limite.
- Aviso falado de perda e de recuperação do GPS, e de alertas encerrados.
- Aviso de volume de mídia baixo.
- Tela Sobre, com atalho para a página de versões.
- Ícone novo.

### Mudado

- Parar os alertas exige segurar o botão. Na notificação, pede confirmação.
- Ajustes em telas separadas, com a bateria sempre acessível.
- Android Gradle Plugin 9 e SDK 37.2 para compilar.

## [0.2.0] - 2026-12-28

### Adicionado

- Painel de direção com o próximo ponto e a distância até ele, a partir de 2 km.
- Lista dos dois pontos seguintes.
- Orientação para tirar o app da economia de bateria.
- Cor de fundo e texto que indicam ponto próximo e excesso de velocidade.

## [0.1.0] - 2026-12-28

### Adicionado

- Alertas por bipe e voz para sete tipos de ponto, com distância ajustada à velocidade.
- Segundo aviso quando a velocidade continua acima do limite.
- Funcionamento com a tela apagada ou com outro app aberto.
- Importação de base em CSV.
