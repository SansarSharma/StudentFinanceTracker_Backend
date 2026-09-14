package com.studentfinancetracker.systemService.Config;

import org.apache.catalina.connector.Connector;
import org.apache.coyote.AbstractProtocol;

import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests InternalConnectorConfig: it adds one connector on the internal port, bound to the loopback
 * address, with a thread pool twice the size of the public one; an address that cannot be resolved
 * stops startup with a message naming server.internal-address.
 *
 * Notes:
 *   - Nothing is started: the customizer runs against a mock server factory, and the connector it
 *     adds is captured and inspected.
 *   - Twice the public pool because the longest call chain (charts to analytics to transactions)
 *     holds two internal threads for one public request.
 */
class InternalConnectorConfigTest {

    private static final int INTERNAL_PORT = 8081;

    private static Connector connectorAddedBy(InternalConnectorConfig config) {
        TomcatServletWebServerFactory factory = mock(TomcatServletWebServerFactory.class);
        config.customize(factory);
        ArgumentCaptor<Connector> added = ArgumentCaptor.forClass(Connector.class);
        verify(factory).addAdditionalConnectors(added.capture());
        return added.getValue();
    }

    private static AbstractProtocol<?> protocolOf(Connector connector) {
        return (AbstractProtocol<?>) connector.getProtocolHandler();
    }

    @Test
    void addsOneConnector_onTheInternalPort_boundToLoopback() {
        Connector connector = connectorAddedBy(new InternalConnectorConfig(INTERNAL_PORT, "127.0.0.1", 200));

        assertThat(connector.getPort()).isEqualTo(INTERNAL_PORT);
        assertThat(protocolOf(connector).getAddress().isLoopbackAddress()).isTrue();
    }

    @Test
    void theInternalPool_isTwiceThePublicPool_soTheDeepestCallChainCanAlwaysFinish() {
        assertThat(protocolOf(connectorAddedBy(new InternalConnectorConfig(INTERNAL_PORT, "127.0.0.1", 200)))
                .getMaxThreads()).isEqualTo(400);
        assertThat(protocolOf(connectorAddedBy(new InternalConnectorConfig(INTERNAL_PORT, "127.0.0.1", 50)))
                .getMaxThreads()).isEqualTo(100);
    }

    @Test
    void anAddressThatCannotBeResolved_stopsStartup_withAClearMessage() {
        InternalConnectorConfig config = new InternalConnectorConfig(INTERNAL_PORT, "[not-an-address]", 200);

        assertThatThrownBy(() -> connectorAddedBy(config))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("server.internal-address");
    }

}
