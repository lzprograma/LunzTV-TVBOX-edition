# LunzTV — ativação por licença

O primeiro acesso ao aplicativo solicita um código de quatro dígitos. Após a validação, a ativação fica registrada localmente no dispositivo.

**Código de teste desta versão: `6841`.**

## Limitação importante

Esta implementação é uma barreira local/offline para testes. Como o aplicativo precisa validar o código sem consultar um serviço externo, o código está presente no cliente e pode ser extraído ou contornado por alguém que modifique o APK. Ela não oferece emissão, expiração, revogação ou licenças vinculadas a uma conta/dispositivo.

Para licenciamento comercial real, a próxima etapa deve ser um serviço HTTPS de emissão e validação, com tokens assinados e revogação no servidor. Não use o código de teste em uma distribuição comercial.
