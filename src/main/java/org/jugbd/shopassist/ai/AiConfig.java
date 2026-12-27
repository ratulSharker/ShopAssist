package org.jugbd.shopassist.ai;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiConfig {

    /**
     * MCP: publishing this provider as a bean is all it takes for the MCP server starter
     * to expose the SAME @Tool methods at http://localhost:8080/mcp to any MCP client.
     */
    @Bean
    ToolCallbackProvider shopToolsForMcp(ShopTools shopTools) {
        return MethodToolCallbackProvider.builder().toolObjects(shopTools).build();
    }
}
