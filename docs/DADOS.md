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

Não envie para o repositório, para issues ou para releases uma base cuja licença não permita redistribuição. Um APK compilado com `dados-locais/alertas.csv` contém a base inteira, então a mesma regra vale para ele.

Cada versão tem dois APKs, um com base e outro sem. A base não fica no repositório, e a licença do código não se aplica a ela.

Em testes, use pontos fictícios como os de [`samples/exemplo.csv`](../samples/exemplo.csv).
