# Desempenho

O app fica horas ligado na viagem, então cada pull request passa por três medições. Todas usam só a base aberta que vai no APK e trajetos fictícios.

| Medição | Onde | Fora do limite |
|---|---|---|
| Pontos examinados por posição do GPS | `WorkloadTest`, no workflow CI | reprova |
| Memória, no trajeto, ao ligar e desligar e ao abrir e fechar o mapa | workflow Desempenho | reprova |
| CPU por posição, comparada com a versão anterior | workflow Desempenho | só avisa |

Não medem bateria nem o consumo num celular de verdade: isso depende de teste na rua.

## Limites

Saíram da 0.9.0, medida em quatro máquinas do GitHub com Android 11, em 31/12/2026. Ficam em `scripts/desempenho/conferir.py` e em `WorkloadTest.kt`.

| Medida | 0.9.0 | Limite |
|---|---|---|
| Pontos examinados por posição, média e máximo | 298 e 674 | 400 e 900 |
| Memória Java em uso | até 12,0 MB | 15 MB |
| Memória nativa em uso | até 18,0 MB | 22 MB |
| Memória total (PSS) | até 43,5 MB | 50 MB |
| Threads | até 45 | 55 |
| Crescimento da memória Java | até 0,1 MB | 0,3 MB |
| Crescimento da memória nativa | até 0,1 MB | 0,4 MB |
| Crescimento da memória total | até 1 MB | 3 MB |
| Crescimento de threads | 0 | 3 |
| Telas na memória ao mesmo tempo | 1 | 1 |
| CPU por posição, contra a versão anterior | de -5% a +5% | +30% |

O crescimento compara o começo com o fim de 2.400 posições (40 minutos de trajeto), de 8 ciclos de desligar, fechar, abrir e ligar e de 8 de abrir o mapa, mexer nele e voltar. Antes dessas 8 há 6 idas ao mapa que não contam: nelas a memória nativa ainda sobe em degraus, até um patamar que se repete em todas as medições. Com o mapa na tela, a medição só informa a memória: ela é do mapa, e sai com ele.

## Quando reprovar

1. Veja a tabela no resumo da execução, em **Actions**.
2. **Crescimento** é quase sempre vazamento: algo guardado a cada posição, ou não liberado ao desligar. Corrija.
3. **Máximo** acima do limite sem crescimento pode ser um custo aceito, como uma base maior. Nesse caso, mude o limite no mesmo PR e explique o motivo.

## Rodar no computador

Num emulador com root (imagem `google_apis`, não `google_play`). O app é desinstalado antes: não use num aparelho com pontos marcados.

```bash
python3 scripts/desempenho/medir.py --novo novo.apk --anterior anterior.apk --saida medicao.json
python3 scripts/desempenho/conferir.py medicao.json
```

`--anterior` é opcional. Os dois APKs precisam ser do tipo release e assinados.
