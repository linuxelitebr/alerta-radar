# Arquitetura

```
CSV → CsvParser → Twins → AlertIndex ─┐
                                      ├→ AlertEngine → Phrases → AlertSpeaker (bipe e voz)
GPS → MonitorService ─────────────────┤        └→ Monitor.state → MainScreen
mapa baixado → RoadSource → Roads ────┘
```

`Twins` soma as bases que vêm no app e junta o resultado com a importada. `core` decide **se** e **quando** avisar. `app` cuida do Android. Toda regra de alerta deve ficar em `core`, onde é testada sem emulador. A tela do mapa (`core/map` e `app/map`) só lê os pontos já carregados. A chuva (`core/rain` e `app/rain`) não participa dos alertas.

## Regras de alerta (`AlertEngine`)

| Regra | Valor |
|---|---|
| Distância do aviso | velocidade × antecedência (10, 15 ou 25 s), entre 150 m e 1 km |
| Lombada | 60% dessa distância, entre 80 m e 500 m |
| Ponto à frente | até 45° do rumo e até 30 m + 15% da distância de afastamento lateral (máximo de 180 m) |
| Radar em estrada, acima de 95 km/h | o afastamento vai a 30 m + 35% da distância, porque depois de uma curva ele aparece fora do rumo |
| Com o mapa do Brasil baixado, radar depois de curva | avisa na mesma distância, medida pela via, se ela passa a até 20 m do radar |
| Com o mapa, radar de outra via | avisa e bipa igual, mas sem "Reduza" nem sirene, se em 3 posições seguidas ele está a mais de 45 m de toda via que o carro possa seguir, ou a mais de 30 m e junto de outra via |
| Pistas paralelas (expressa, central e local) | radares a até 80 m um do outro, com limites diferentes e mais de 8 m de afastamento lateral entre si: uma fala com todos os limites, que também aparecem no painel; sirene e "REDUZA" só acima do maior. A menos de 300 m, só o mais próximo do trajeto manda reduzir |
| Exibição na tela | até 3 pontos à frente, a até 2 km em linha reta |
| Excesso na tela | só depois do aviso do ponto, se mais de 2 km/h acima do limite |
| Pontos colados | mesmo grupo a até 30 m: uma fala só, salvo se o limite for menor; bipes e sirene seguem até o último, com o menor limite |
| Radar sem limite na base | vale o de outro ponto do mesmo lugar, se houver; senão, a voz pede para conferir a placa, sem "Reduza"; cortada, essa fala sempre volta |
| Pontos em sequência | de 30 a 80 m: o segundo ganha um aviso curto ("Outro radar à frente") quando o primeiro passa, se estiver a até 15 m da linha do rumo; pedágio não |
| Mesmo radar nas duas bases | um ponto de cada base, o mais próximo um do outro, até 50 m (30 m para lombadas, 15 m se o limite for diferente): tratado como pontos colados, com o menor limite |
| Segundo aviso | a 6 s do ponto (mínimo de 80 m): "Reduza" se mais de 2 km/h acima do limite; senão, um bipe, só em radares e semáforos |
| Bipes progressivos | ligados por padrão, a mais de 20 km/h; mudam a 7 e 3,5 s do pico, que fica 50 a 200 m antes do ponto (padrão de 100 m, mais 1 s para compensar o atraso do GPS) |
| Sirene | só em ponto que mede velocidade: liga a mais de 2 km/h acima do limite e desliga ao chegar nele; sem limite na base, bipes fortes no ritmo dos discretos, com a mesma antecedência |
| Com bipes progressivos | o aviso de radar soma a distância do pico, e o "Reduza" sai 4,5 s antes dele |
| GPS sem velocidade ou rumo | calculados pelo deslocamento dos últimos 3 a 10 s (`Motion`), desde que supere o erro do GPS; o que o GPS informa não muda |
| Repetição | liberada 200 m depois de passar, ou ao se afastar do ponto |
| Sem avisos | abaixo de 10 km/h ou com precisão do GPS pior que 100 m; nesse caso a tela avisa na hora e a voz, após 15 s e a cada 5 min |

A busca usa uma grade de células de 0,01°, então o custo por posição não depende do tamanho da base.

## Marcar um ponto (`Marking`)

| Toque no "+" | O que acontece |
|---|---|
| Andando, a mais de 5 km/h | guarda posição, direção e hora; o ponto fica pendente |
| Parado | guarda o ponto como pendente e abre a escolha do tipo, em que um toque já salva; radar pede também o limite. Voltar descarta |
| "Desfazer", por 8 s depois de salvar parado | remove o ponto e volta à escolha, no mesmo lugar; some se o veículo andar |
| Repetido, em até 3 s e 100 m, ou a até 15 m de um pendente | é o mesmo ponto, com o mesmo bipe |
| Precisão pior que 30 m, ou posição de mais de 3 s atrás | não marca: som grave e mensagem |

Os pendentes ficam em `pontos-pendentes.csv`, fora do índice de alertas.

## Chance de chuva (`RainTracker`)

Desligada por padrão. Funciona só com os alertas ligados.

| Regra | Valor |
|---|---|
| Consulta | a cada 15 min; no começo da viagem, uma vez aos 5 min, quando já se sabe a direção |
| Sem resposta | tenta de novo em 1, 2 e depois a cada 5 min; pedido recusado espera 15 min |
| Lugares | aqui e, na estrada, onde o veículo estará em 30 e 60 min, pelo caminho dos últimos 10 min |
| Na cidade ou parado | um lugar só, se em meia hora o veículo andaria menos de 12 km |
| Consenso | três centros na mesma consulta: GFS (americano), ICON (alemão) e ECMWF (europeu). Um centro prevê chuva com 60% ou mais, e a chuva é provável quando a maioria prevê: 2 de 3, 2 de 2 ou 1 de 1, conforme quantos responderam |
| Número no painel | a chance do meio entre as três; com dois centros, a menor |
| Um centro só | o painel diz "1 de 3 previsões diz que chove", sem azul e sem voz |
| Voz | uma vez, quando a chuva é provável; só volta a valer depois de todas as chances caírem abaixo de 40% |
| Sem sinal | mostra a última previsão, com a hora da consulta, por até 12 h |

A consulta roda em outra thread. A fala não tem bipe, só sai sem radar por perto e com a voz livre, e qualquer aviso a corta na hora. Cortada, tenta de novo até três vezes em 10 minutos. Para trocar o serviço de clima, implemente `RainSource`.

## Decisões

- **Nenhum radar perde a fala por causa de outro** (`SpeechQueue`). O "Reduza" passa na frente e corta o que estiver tocando. A fala cortada, ou a que esperou mais de 6 s, sai depois sem a distância, se o carro ainda não chegou ao radar.
- **Bipe da marcação fora da fila de avisos.** Na fila, ele atrasaria a fala de um radar.
- **Confirmação só para o que foi marcado andando.** Ali há o ajuste do lugar, porque o toque costuma sair depois do obstáculo. Parado, "Desfazer" corrige o toque errado sem custar um toque a mais a quem acertou.
- **Classificar só com o carro parado.** Acima de 10 km/h, o painel volta a ocupar a tela.
- **GPS direto do Android, sem Google Play Services.** Funciona em aparelhos sem Google e não acrescenta dependência proprietária.
- **O mapa nunca cala um radar** (`RoadAhead`). Para adiantar um aviso, ele segue só a via do carro. Para tirar um "Reduza", considera todas as vias em que o carro possa estar ou entrar, com alças e bifurcações, e ainda exige que nenhum radar colado seja da via dele. Na dúvida, sem mapa ou fora das vias, valem as regras de antes.
- **Só as vias em volta ficam na memória.** `NearbyRoads` lê 5 km para cada lado em segundo plano e relê a cada 3 km.
- **Serviço em primeiro plano do tipo `location`, iniciado com o app visível.** Dispensa a permissão de localização em segundo plano e atende à restrição de áudio em segundo plano do Android 17.
- **Sem reinício automático.** Um serviço recriado pelo sistema não recebe o GPS. O app mostra uma notificação em vez de parecer ativo.
- **Segurar para parar.** Um toque acidental não pode deixar o motorista sem alertas. O tempo é contado por quadro, porque o Android pode estar com as animações desligadas.
- **Janelinha em picture-in-picture.** Dispensa a permissão de sobrepor outros apps.
- **Internet só a pedido.** A exceção é a chance de chuva, que consulta sozinha depois que a pessoa a liga. O app consulta a última versão no GitHub quando a pessoa toca no botão, sem tarefa em segundo plano, e o download da versão é no navegador. Os mapas são a outra exceção, também só a pedido. Lê só o desvio de `releases/latest`, porque a API limita consultas por IP. Sozinho, ele apenas lembra de verificar, 60 dias depois da instalação ou da última verificação. Num APK pessoal com o MapaRadar embutido, o lembrete espera a primeira importação e a verificação avisa que a versão pública por cima tira essa base.
- **Mapa fora do APK, em formato próprio.** O app continua pequeno, e quem só quer os alertas não baixa nada. Detalhes em [MAPA.md](MAPA.md).
- **Sempre escuro, com fundo preto.** Emite menos luz à noite.
- **Bipe independente da voz.** Se a síntese falhar, o alerta ainda soa. O app reconecta ao sintetizador, no máximo a cada 30 s, e repete a fala. As chamadas a ele saem de uma thread própria (`Voice`): congelado, ele prenderia o GPS e os bipes.
- **Nada falha calado.** Sem GPS, sem som ou encerrado pelo Android, o app avisa por voz ou notificação. Um caso novo de falha precisa do seu aviso.
- **Importação atômica.** O arquivo novo só substitui o atual depois de lido com sucesso.
