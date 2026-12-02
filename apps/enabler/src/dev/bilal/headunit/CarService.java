package dev.bilal.headunit;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.view.KeyEvent;

/**
 * Client for the BWIC car service (com.bw.car), present on "Yato" units. Used for two things:
 * a full unit restart, and (optionally) receiving the steering-wheel voice key.
 * Interfaces and transaction numbers were read from the firmware; see the repo README.
 */
final class CarService implements ServiceConnection {
    static final String ICAR = "bw.car.ICar", IINPUT = "bw.car.input.ICarInput", ILISTENER = "bw.car.input.ICarInputListener", ISETTING = "bw.car.settings.ICarSetting";
    static final int GET_CAR_SERVICE = 2, REGISTER_INPUT = 2, ON_KEY = 2;
    /** ICarSetting.reboot(int). 21 on the same interface is factory reset: never change this number. */
    static final int REBOOT = 22;
    static final int REBOOT_FULL = 0;      // 0 = whole unit, 1 = Android only. Full is the one that re-detects a phone.
    static final int KEY_VOICE = 1050, PRIORITY_HIGH = 3;

    interface Keys { void onVoiceKey(boolean down); }

    private final Context ctx;
    private final Keys keys;
    private volatile IBinder car;
    private KeyListener listener;

    CarService(Context c, Keys k) { ctx = c; keys = k; }

    boolean bind() {
        if (!Unit.hasPackage(ctx, Unit.BW_CAR_PKG)) return false;
        try { return ctx.bindService(new Intent(ICAR).setComponent(new ComponentName(Unit.BW_CAR_PKG, "com.bw.car.CarService")), this, Context.BIND_AUTO_CREATE); }
        catch (Exception e) { return false; }
    }

    boolean connected() { return car != null; }

    @Override public void onServiceConnected(ComponentName n, IBinder b) { car = b; if (keys != null) registerVoiceKey(); }
    @Override public void onServiceDisconnected(ComponentName n) { car = null; }

    private IBinder sub(String name) throws RemoteException {
        IBinder c = car; if (c == null) return null;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try { d.writeInterfaceToken(ICAR); d.writeString(name); c.transact(GET_CAR_SERVICE, d, r, 0); r.readException(); return r.readStrongBinder(); }
        finally { d.recycle(); r.recycle(); }
    }

    /** Asks the car service to restart the whole unit. Returns false if it could not be asked. */
    boolean restartUnit() {
        try {
            IBinder s = sub("car_setting"); if (s == null) return false;
            Parcel d = Parcel.obtain(), r = Parcel.obtain();
            try { d.writeInterfaceToken(ISETTING); d.writeInt(REBOOT_FULL); s.transact(REBOOT, d, r, 0); r.readException(); return true; }
            finally { d.recycle(); r.recycle(); }
        } catch (Exception e) { return false; }
    }

    private void registerVoiceKey() {
        try {
            IBinder in = sub("car_input"); if (in == null) return;
            if (listener == null) listener = new KeyListener(keys);
            Parcel d = Parcel.obtain(), r = Parcel.obtain();
            try {
                d.writeInterfaceToken(IINPUT); d.writeStrongBinder(listener);
                d.writeIntArray(new int[]{KEY_VOICE}); d.writeIntArray(new int[]{PRIORITY_HIGH});
                in.transact(REGISTER_INPUT, d, r, 0); r.readException();
            } finally { d.recycle(); r.recycle(); }
        } catch (Exception e) { }
    }

    static final class KeyListener extends Binder {
        final Keys k; KeyListener(Keys k) { this.k = k; attachInterface(null, ILISTENER); }
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code != ON_KEY) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(ILISTENER);
            KeyEvent ev = data.readInt() != 0 ? KeyEvent.CREATOR.createFromParcel(data) : null;
            if (reply != null) reply.writeNoException();
            if (ev != null && ev.getKeyCode() == KEY_VOICE) {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && ev.getRepeatCount() == 0) k.onVoiceKey(true);
                else if (ev.getAction() == KeyEvent.ACTION_UP) k.onVoiceKey(false);
            }
            return true;
        }
    }
}
