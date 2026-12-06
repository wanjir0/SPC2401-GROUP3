package kyu.campusgrade.server;

import kyu.campusgrade.common.Config;

import java.rmi.ConnectException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

/** Exports GradeService and binds it in the registry (starts a registry if none is running). */
public class ServerMain {
    public static void main(String[] args) throws Exception {
        GradeServiceImpl service = new GradeServiceImpl();
        int port = Config.port();
        Registry registry = LocateRegistry.getRegistry(port);
        try {
            registry.rebind(Config.SERVICE_NAME, service);
        } catch (ConnectException noRegistry) {
            registry = LocateRegistry.createRegistry(port);
            registry.rebind(Config.SERVICE_NAME, service);
        }
        System.out.println("READY " + Config.SERVICE_NAME + " bound on port " + port);
    }
}
