# Dados

## Formato

CSV em UTF-8, separado por vírgula, sem cabeçalho:

```
longitude,latitude,Descrição - 60 kmh@60
```

- **Longitude vem antes da latitude.**
- O número depois do `@` é o limite em km/h. `0` significa "não informado".
- Maiúsculas e acentos na descrição não importam.
- Linhas inválidas são ignoradas e contadas na importação.

Descrições reconhecidas: `Radar Fixo`, `Radar Movel`, `Semaforo com Radar`, `Semaforo com Camera`, `Lombada`, `Pedagio` e `Policia Rodoviaria`. Qualquer outra vira "Ponto de alerta".

## Bases de terceiros

Não envie para o repositório, para issues ou para releases uma base cuja licença não permita redistribuição. Um APK compilado com um arquivo em `dados-locais/` contém a base inteira, então a mesma regra vale para ele.

O [MapaRadar](https://www.maparadar.com) licencia os dados em CC BY-NC-ND 4.0 e não permite redistribuí-los em apps, mesmo sem fins lucrativos (seção 2 dos [Termos de Uso](https://www.maparadar.com/termos.html)). Por isso, o repositório e os releases não trazem a base: cada pessoa baixa e importa a sua. A licença do código não se aplica aos dados.

Em testes, use pontos fictícios como os de [`samples/exemplo.csv`](../samples/exemplo.csv).
