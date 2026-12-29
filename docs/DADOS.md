# Dados

## Formato

CSV em UTF-8, separado por vírgula, sem cabeçalho:

```
longitude,latitude,Descrição - 60 kmh@60
```

- **Longitude vem antes da latitude.**
- O número depois do `@` é o limite em km/h. `0` significa "não informado".
- Maiúsculas e acentos na descrição não importam.
- Linhas iniciadas por `#` são comentários.
- Linhas inválidas são ignoradas e contadas na importação.

Descrições reconhecidas: `Radar Fixo`, `Radar Movel`, `Semaforo com Radar`, `Semaforo com Camera`, `Lombada`, `Pedagio` e `Policia Rodoviaria`. Qualquer outra vira "Ponto de alerta".

## Origens

O app soma três origens. Pontos do mesmo grupo a até 80 m geram um só aviso.

| Origem | Onde fica | Quem muda |
|---|---|---|
| Base principal | arquivo importado, em geral do MapaRadar | cada importação a substitui |
| Comunidade | [`dados/comunidade.csv`](../dados/comunidade.csv), dentro do APK | pull request |
| Meus pontos de alerta | só no aparelho | botão "+" do painel |

## Enviar pontos para a comunidade

1. Com os alertas ligados, pare no local, toque em **+**, escolha o tipo e confirme.
2. Em **Meus pontos de alerta**, toque em **Exportar pontos**.
3. Copie as linhas para o fim de [`dados/comunidade.csv`](https://github.com/linuxelitebr/alerta-radar/edit/main/dados/comunidade.csv) e abra um pull request.

Regras:

- Só pontos que você viu e marcou no local. **Não copie do MapaRadar, do Waze, do Google Maps nem de outra base.**
- O arquivo é público e mostra lugares por onde você passa. Tire os pontos perto de casa se isso incomodar.
- Ao enviar, você coloca os pontos em domínio público ([CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/deed.pt-br)).

Os pontos aceitos entram no app na versão seguinte.

## Bases de terceiros

Não envie para o repositório, para issues ou para releases uma base cuja licença não permita redistribuição. Um APK compilado com um arquivo em `dados-locais/` contém a base inteira, então a mesma regra vale para ele.

O [MapaRadar](https://www.maparadar.com) licencia os dados em CC BY-NC-ND 4.0 e não permite redistribuí-los em apps, mesmo sem fins lucrativos (seção 2 dos [Termos de Uso](https://www.maparadar.com/termos.html)). Por isso, o repositório e os releases não trazem a base: cada pessoa baixa e importa a sua. A licença do código não se aplica aos dados.

Em testes, use pontos fictícios como os de [`samples/exemplo.csv`](../samples/exemplo.csv).
