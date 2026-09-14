package com.studentfinancetracker.systemService.Config;

import org.apache.catalina.connector.Connector;
import org.apache.coyote.AbstractProtocol;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Adds a second Tomcat connector for the service-to-service API. The public connector on
 * server.port is created by Spring Boot as usual; this one listens on server.internal-port and is
 * bound to server.internal-address (127.0.0.1 by default), so /internal/** cannot be reached from
 * outside the host. SecurityConfig additionally denies /internal/** on the public port, and the
 * service token is a third barrier.
 *
 * Flow:
 *   1. Create an HTTP connector on the internal port.
 *   2. Bind it to the internal address. An address that cannot be resolved stops the application at
 *      startup.
 *   3. Give it a thread pool twice the size of the public one.
 *   4. Register it with the embedded Tomcat.
 *
 * Used by: Spring Boot, at startup (WebServerFactoryCustomizer).
 *
 * Notes:
 *   - Why twice the public pool: the longest call chain (charts to analytics to transactions) holds
 *     two internal threads for one public request. With equal pools, a burst that filled the public
 *     pool could leave every internal thread waiting on a call that no thread is free to serve.
 *     Threads are created on demand, so the larger limit costs nothing when idle.
 */
@Component
public class InternalConnectorConfig implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

   private final int internalPort;
   private final String internalAddress;
   private final int publicMaxThreads;

   public InternalConnectorConfig(@Value("${server.internal-port}") int internalPort,
                                  @Value("${server.internal-address:127.0.0.1}") String internalAddress,
                                  @Value("${server.tomcat.threads.max:200}") int publicMaxThreads) {
       this.internalPort = internalPort;
       this.internalAddress = internalAddress;
       this.publicMaxThreads = publicMaxThreads;
   }

   @Override
   public void customize(TomcatServletWebServerFactory factory) {
       Connector connector = new Connector();
       connector.setPort(internalPort);
       if (connector.getProtocolHandler() instanceof AbstractProtocol<?> protocol) {
           try {
               protocol.setAddress(InetAddress.getByName(internalAddress));
           } catch (UnknownHostException e) {
               throw new IllegalStateException("Invalid server.internal-address: " + internalAddress, e);
           }
           protocol.setMaxThreads(2 * publicMaxThreads);
       }
       factory.addAdditionalConnectors(connector);
   }

}
