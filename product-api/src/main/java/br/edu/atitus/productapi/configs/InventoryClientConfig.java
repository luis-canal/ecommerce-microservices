package br.edu.atitus.productapi.configs;

import br.edu.atitus.productapi.clients.InventoryClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.time.Duration;

@Configuration
public class InventoryClientConfig {

    @Bean
    InventoryClient inventoryClient(
            RestClient.Builder builder,
            @Value("${product.clients.inventory-api.base-url:http://inventory-api}") String baseUrl
    ) {
        // Timeouts curtos: a disponibilidade é complementar e não pode atrasar o catálogo.
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(1));
        requestFactory.setReadTimeout(Duration.ofSeconds(1));

        // clone(): o builder com load balancer é compartilhado com o cliente de moedas.
        RestClient restClient = builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
        RestClientAdapter adapter = RestClientAdapter.create(restClient);

        HttpServiceProxyFactory factory = HttpServiceProxyFactory.builderFor(adapter).build();

        return factory.createClient(InventoryClient.class);
    }
}
