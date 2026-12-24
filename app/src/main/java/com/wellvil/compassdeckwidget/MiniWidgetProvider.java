package com.wellvil.compassdeckwidget;

/** ミニ 2×2 (コンパス盤＋方位文字＋角度のみ)。 */
public class MiniWidgetProvider extends BaseCompassWidgetProvider {
    @Override
    protected CompassUpdater.Kind kind() {
        return CompassUpdater.Kind.MINI;
    }
}
