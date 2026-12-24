package app.webmirror.android.independent;
import android.view.Surface;
import android.os.IBinder;
interface IDisplayService {
    void destroy() = 16777114;
    void attachOwner(IBinder owner) = 1;
    int create(in Surface surface, int width, int height, int dpi) = 2;
    void resize(in Surface surface, int width, int height, int dpi) = 3;
    void releaseDisplay() = 4;
    void launch(String component) = 5;
    void touch(int action, int pointerId, float x, float y) = 6;
    void key(int keyCode) = 7;
    void text(String value) = 8;
}
