package com.expensetracker.web;

import org.eclipse.jetty.annotations.AnnotationConfiguration;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.webapp.WebAppContext;

import java.io.File;

/**
 * Boots an embedded Jetty 11 server hosting the Servlets + JSPs under
 * src/main/webapp.
 *
 * Run with:   mvn compile exec:java
 * (the exec-maven-plugin in pom.xml points its mainClass here)
 *
 * We deliberately use the on-disk webapp directory rather than packing the
 * webapp into the jar. For a dev workflow this is much nicer: change a JSP,
 * refresh the browser, see the result \u2014 no rebuild.
 *
 * The console app (ExpenseTrackerApp) is untouched and can still be run
 * via the shaded jar.
 */
public final class WebMain {

    private static final int DEFAULT_PORT = 8080;
    private static final String WEBAPP_DIR = "src/main/webapp";

    private WebMain() { }

    public static void main(String[] args) throws Exception {
        int port = portFromArgs(args, DEFAULT_PORT);

        Server server = new Server(port);

        WebAppContext ctx = new WebAppContext();
        ctx.setContextPath("/");

        // Make Jetty actually scan the classpath for ServletContainerInitializers
        // — specifically JettyJasperInitializer, which wires JSP support.
        ctx.addConfiguration(new AnnotationConfiguration());

        // The webapp's own classes live in target/classes during dev. We need
        // them on the *webapp* classpath (not just the server's) so that
        // @WebServlet / @WebListener / @WebFilter annotation scanning picks
        // them up — otherwise servlets never register and every request 404s.
        ctx.setExtraClasspath(new File("target/classes").getAbsolutePath());

        // Force the annotation scanner to look at the project's own classes
        // dir. Without this Jetty assumes only WEB-INF/classes inside the
        // webapp dir is interesting.
        ctx.setAttribute(
                "org.eclipse.jetty.server.webapp.WebInfIncludeJarPattern",
                ".*/classes/?|.*\\.jar$");

        File webappDir = new File(WEBAPP_DIR);
        if (!webappDir.isDirectory()) {
            throw new IllegalStateException(
                    "Cannot find webapp directory at " + webappDir.getAbsolutePath()
                            + " \u2014 run from the project root.");
        }
        ctx.setResourceBase(webappDir.getAbsolutePath());

        // JSP support: tell Jetty to scan the runtime classpath so Jasper can
        // pick up the apache-jsp and JSTL TLDs we declared in pom.xml.
        // A broad ".*\.jar$" pattern is fine in dev \u2014 startup is still fast.
        ctx.setAttribute(
                "org.eclipse.jetty.server.webapp.ContainerIncludeJarPattern",
                ".*\\.jar$");

        // We want stack traces on screen during development. Production builds
        // would switch this off.
        ctx.setThrowUnavailableOnStartupException(true);

        server.setHandler(ctx);

        // Shut down cleanly on Ctrl+C so the database pool's JVM hook fires.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                System.out.println();
                System.out.println("[web] shutting down...");
                server.stop();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, "jetty-shutdown"));

        server.start();
        System.out.println();
        System.out.println("================================================");
        System.out.println("  Expense Tracker web app running");
        System.out.println("  Open http://localhost:" + port + "/");
        System.out.println("  Ctrl+C to stop");
        System.out.println("================================================");
        server.join();
    }

    private static int portFromArgs(String[] args, int defaultPort) {
        if (args == null || args.length == 0) return defaultPort;
        try {
            return Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            System.err.println("[web] ignoring non-numeric port argument: " + args[0]);
            return defaultPort;
        }
    }
}
