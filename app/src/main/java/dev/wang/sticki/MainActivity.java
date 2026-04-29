package dev.wang.sticki;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.Window;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import dev.wang.sticki.fragment.NotesFragment;
import dev.wang.sticki.fragment.ProfileFragment;
import dev.wang.sticki.fragment.TimelineFragment;
import dev.wang.sticki.util.AppLocaleManager;

public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNavigationView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppLocaleManager.applyStoredLocale(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Window window = getWindow();
        View decorView = window.getDecorView();
        decorView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        decorView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        // 沉浸状态栏(给任务栏上透明的色)
        window.setStatusBarColor(Color.TRANSPARENT);
        // 沉浸导航栏（设置透明色）
        window.setNavigationBarColor(Color.TRANSPARENT);

        bottomNavigationView = findViewById(R.id.bottom_navigation);
        // 取消着色 避免颜色覆盖
        bottomNavigationView.setItemIconTintList(null);

        // 默认加载便签页
        loadFragment(new NotesFragment());
        bottomNavigationView.getMenu().findItem(R.id.nav_notes).setChecked(true);
        bottomNavigationView.setOnItemSelectedListener(item -> {
            Fragment selectedFragment;
            if (item.getItemId() == R.id.nav_notes) {
                selectedFragment = new NotesFragment();
            } else if (item.getItemId() == R.id.nav_timeline) {
                selectedFragment = new TimelineFragment();
            } else {
                selectedFragment = new ProfileFragment();
            }
            return loadFragment(selectedFragment);
        });
    }

    private boolean loadFragment(Fragment fragment) {
        if (fragment != null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .commit();
            return true;
        }
        return false;
    }
}
