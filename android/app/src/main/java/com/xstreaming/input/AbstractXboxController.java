package com.xstreaming.input;

import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.os.SystemClock;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public abstract class AbstractXboxController extends AbstractController {
    protected final UsbDevice device;
    protected final UsbDeviceConnection connection;

    private Thread inputThread;
    private boolean stopped;
    private int fastFailures;
    private boolean loggedFirstRead;

    protected UsbEndpoint inEndpt, outEndpt;

    public AbstractXboxController(UsbDevice device, UsbDeviceConnection connection, int deviceId, UsbDriverListener listener) {
        super(deviceId, listener, device.getVendorId(), device.getProductId());
        this.device = device;
        this.connection = connection;
//        this.type = MoonBridgsANALOG_TRIGGERS | MoonBridge.LI_CCAP_RUMBLE;
        this.buttonFlags =
                ControllerPacket.A_FLAG | ControllerPacket.B_FLAG | ControllerPacket.X_FLAG | ControllerPacket.Y_FLAG |
                        ControllerPacket.UP_FLAG | ControllerPacket.DOWN_FLAG | ControllerPacket.LEFT_FLAG | ControllerPacket.RIGHT_FLAG |
                        ControllerPacket.LB_FLAG | ControllerPacket.RB_FLAG |
                        ControllerPacket.LS_CLK_FLAG | ControllerPacket.RS_CLK_FLAG |
                        ControllerPacket.BACK_FLAG | ControllerPacket.PLAY_FLAG | ControllerPacket.SPECIAL_BUTTON_FLAG;
    }

    private Thread createInputThread() {
        return new Thread() {
            public void run() {
                try {
                    // Delay for a moment before reporting the new gamepad and
                    // accepting new input. This allows time for the old InputDevice
                    // to go away before we reclaim its spot. If the old device is still
                    // around when we call notifyDeviceAdded(), we won't be able to claim
                    // the controller number used by the original InputDevice.
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }

                // Report that we're added _before_ reporting input
                notifyDeviceAdded();

                while (!isInterrupted() && !stopped) {
                    byte[] buffer = new byte[64];

                    int res;

                    //
                    // There's no way that I can tell to determine if a device has failed
                    // or if the timeout has simply expired. We'll check how long the transfer
                    // took to fail and assume the device failed if it happened before the timeout
                    // expired.
                    //

                    do {
                        // Read the next input state packet
                        long lastMillis = SystemClock.uptimeMillis();
                        res = connection.bulkTransfer(inEndpt, buffer, buffer.length, 3000);

                        // If we get a zero length response, treat it as an error
                        if (res == 0) {
                            res = -1;
                        }

                        if (res == -1 && SystemClock.uptimeMillis() - lastMillis < 1000) {
                            // A fast failure usually means the device is gone, but
                            // some composite controllers (e.g. Flydigi Vader 5 Pro)
                            // can fail the first reads while their other interfaces
                            // settle. Only give up after repeated fast failures.
                            fastFailures++;
                            Log.d("UsbDriverService AbstractXboxController.java",
                                    "Fast read failure " + fastFailures);
                            if (fastFailures >= 10) {
                                Log.d("UsbDriverService AbstractXboxController.java", "Detected device I/O error");
                                AbstractXboxController.this.stop();
                                break;
                            }
                            try {
                                Thread.sleep(200);
                            } catch (InterruptedException e) {
                                return;
                            }
                        } else if (res > 0) {
                            fastFailures = 0;
                            if (!loggedFirstRead) {
                                loggedFirstRead = true;
                                StringBuilder hex = new StringBuilder();
                                for (int i = 0; i < Math.min(res, 20); i++) {
                                    hex.append(String.format("%02x ", buffer[i]));
                                }
                                Log.d("UsbDriverService AbstractXboxController.java",
                                        "First read " + res + " bytes: " + hex);
                            }
                        }
                    } while (res == -1 && !isInterrupted() && !stopped);

                    if (res == -1 || stopped) {
                        break;
                    }

                    if (handleRead(ByteBuffer.wrap(buffer, 0, res).order(ByteOrder.LITTLE_ENDIAN))) {
                        // Report input if handleRead() returns true
                        reportInput();
                    }
                }
            }
        };
    }

    private String describeInterfaces() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface iface = device.getInterface(i);
            sb.append(String.format(" if%d(class=%02x sub=%02x proto=%02x eps=%d)",
                    i, iface.getInterfaceClass(), iface.getInterfaceSubclass(),
                    iface.getInterfaceProtocol(), iface.getEndpointCount()));
            for (int j = 0; j < iface.getEndpointCount(); j++) {
                UsbEndpoint endpt = iface.getEndpoint(j);
                sb.append(String.format(" [%02x %s type=%d]",
                        endpt.getAddress(),
                        endpt.getDirection() == UsbConstants.USB_DIR_IN ? "IN" : "OUT",
                        endpt.getType()));
            }
        }
        return sb.toString();
    }

    public boolean start() {
        UsbLog.log(String.format("start vid=%04x pid=%04x%s",
                device.getVendorId(), device.getProductId(), describeInterfaces()));
        Log.d("UsbDriverService AbstractXboxController.java",
                String.format("start vid=%04x pid=%04x%s",
                        device.getVendorId(), device.getProductId(), describeInterfaces()));

        // Claim every interface to kick the kernel driver off, but only
        // interface 0 carries the input we read. Composite controllers
        // (e.g. Flydigi Vader 5 Pro exposes 4 interfaces) may refuse to
        // hand over an auxiliary interface; that must not stop input.
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface iface = device.getInterface(i);

            boolean claimed = connection.claimInterface(iface, true);
            UsbLog.log("claimInterface " + i + " result=" + claimed);
            if (!claimed) {
                Log.d("UsbDriverService AbstractXboxController.java",
                        "Failed to claim interface " + i);
                if (i == 0) {
                    startError = "claim interface 0 failed";
                    return false;
                }
            }
        }

        // Find the endpoints on interface 0. If there are duplicates,
        // the first IN/OUT pair wins instead of failing outright.
        UsbInterface iface = device.getInterface(0);
        for (int i = 0; i < iface.getEndpointCount(); i++) {
            UsbEndpoint endpt = iface.getEndpoint(i);
            if (endpt.getDirection() == UsbConstants.USB_DIR_IN) {
                if (inEndpt == null) {
                    inEndpt = endpt;
                }
            }
            else if (endpt.getDirection() == UsbConstants.USB_DIR_OUT) {
                if (outEndpt == null) {
                    outEndpt = endpt;
                }
            }
        }

        // Make sure the required endpoints were present
        if (inEndpt == null || outEndpt == null) {
            startError = "missing endpoint in=" + (inEndpt != null)
                    + " out=" + (outEndpt != null) + describeInterfaces();
            Log.d("UsbDriverService AbstractXboxController.java", startError);
            return false;
        }

        // Run the init function
        if (!doInit()) {
            startError = "init failed";
            return false;
        }

        // Start listening for controller input
        inputThread = createInputThread();
        inputThread.start();

//        rumble((short)65535, (short)65535);

        return true;
    }

    public void stop() {
        if (stopped) {
            return;
        }

        stopped = true;

        // Cancel any rumble effects
        rumble((short)0, (short)0);

        // Stop the input thread
        if (inputThread != null) {
            inputThread.interrupt();
            inputThread = null;
        }

        // Close the USB connection
        connection.close();

        // Report the device removed
        notifyDeviceRemoved();
    }

    protected abstract boolean handleRead(ByteBuffer buffer);
    protected abstract boolean doInit();
}
