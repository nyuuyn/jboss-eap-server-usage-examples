package org.example.eap;

import jakarta.annotation.Resource;
import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/hello")
@RequestScoped
public class HelloResource {

    // Resolved from the naming subsystem binding configured in configure-server.cli
    @Resource(lookup = "java:global/greeting")
    private String greeting;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Response hello() {
        return Response.ok("{\"message\":\"Hello, " + greeting + "!\"}").build();
    }
}