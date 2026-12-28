# Roadmap

Ideias em ordem de prioridade. Sem datas: o projeto avança conforme o uso real. Para sugerir algo, abra uma issue.

## Próxima versão

- **Aviso de base antiga.** Sinal na tela quando a base tiver mais de 35 dias, com orientação para baixar e importar a mais nova. Funciona sem internet, pela data da base.
- **Bipes progressivos (opcional).** Bipes mais frequentes e mais agudos conforme o radar se aproxima. Desligado de início.
- **Encerrar sozinho após 30 minutos parado**, com aviso falado, para não gastar bateria quando o usuário esquece os alertas ligados.
- **Publicação automática.** Criar o release com os APKs a partir da tag. Depende dos segredos descritos em [PUBLICACAO.md](PUBLICACAO.md).

## Depois

- Silenciar um ponto, para radar removido ou da pista contrária.
- Botão nas Configurações rápidas do Android.
- Testes automáticos de tela, som e GPS.
- Play Store.

## Em avaliação

- **Base aberta da ANTT.** Radares das rodovias federais concedidas, em licença Creative Commons Atribuição, com o sentido da via. Pode reduzir avisos da pista contrária. Não cobre cidades nem as demais rodovias.
- **Previsão de chuva no caminho.** Útil para motociclistas, mas exige a permissão de internet e o envio da localização a um serviço externo. Só entraria desligada de início, com a posição arredondada e sem uso quando o usuário não ativar.

## Descartado por enquanto

- **Frase "reduza ou poderá ser multado".** O aviso "Reduza! Limite 60." já diz o que fazer em menos tempo, o que importa perto do radar.
- **Radares enviados por usuários.** Exigem servidor, moderação e internet.
- **Android Auto.** Restrito para apps instalados fora da loja.
