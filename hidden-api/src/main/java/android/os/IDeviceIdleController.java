package android.os;

public interface IDeviceIdleController extends IInterface {
    String[] getSystemPowerWhitelist() throws RemoteException;

    String[] getUserPowerWhitelist() throws RemoteException;

    String[] getFullPowerWhitelist() throws RemoteException;

    void addPowerSaveWhitelistApp(String name) throws RemoteException;

    void removePowerSaveWhitelistApp(String name) throws RemoteException;

    abstract class Stub extends Binder implements IDeviceIdleController {
        public static IDeviceIdleController asInterface(IBinder obj) {
            throw new RuntimeException("Stub!");
        }
    }
}
