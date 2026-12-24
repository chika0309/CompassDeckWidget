package com.wellvil.compassdeckwidget;

/** ワイド 4×2 (コンパス盤＋方位・角度・速度・住所)。 */
public class WideWidgetProvider extends BaseCompassWidgetProvider {
    @Override
    protected CompassUpdater.Kind kind() {
        return CompassUpdater.Kind.WIDE;
    }
}
