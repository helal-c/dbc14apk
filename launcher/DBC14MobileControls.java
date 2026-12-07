package com.winlator.inputcontrols;

/** Labels describe existing Xbox mappings; no timing macros and no game state detection. */
public final class DBC14MobileControls {
    public static final String[] MODES={"Classic","Batting","Bowling","Fielding"};
    private DBC14MobileControls(){}
    public static int clampMode(int mode){return Math.max(0,Math.min(MODES.length-1,mode));}
    public static float axisStrength(float magnitude,float deadZone,float sensitivity) {
        float d=Math.max(0.02f,Math.min(0.30f,deadZone));
        float gain=Math.max(0.65f,Math.min(1.80f,sensitivity));
        return Math.max(0f,Math.min(1f,(magnitude-d)/(1f-d)*gain));
    }
    public static String label(int mode,Binding b) {
        switch (clampMode(mode)) {
            case 1:
                switch (b) {
                    case GAMEPAD_BUTTON_L2: return "LOFT";
                    case GAMEPAD_BUTTON_R2: return "DEFEND";
                    case GAMEPAD_BUTTON_L1: return "UNORTH.";
                    case GAMEPAD_BUTTON_R1: return "ADVANCE";
                    case GAMEPAD_BUTTON_X: return "RUN";
                    case GAMEPAD_BUTTON_Y: return "DIVE";
                    case GAMEPAD_BUTTON_B: return "CANCEL";
                    case GAMEPAD_LEFT_THUMB_UP: return "FOOTWORK";
                    case GAMEPAD_RIGHT_THUMB_UP: return "SHOT";
                    default: return null;
                }
            case 2:
                switch (b) {
                    case GAMEPAD_BUTTON_A: return "GOOD";
                    case GAMEPAD_BUTTON_Y: return "FULL";
                    case GAMEPAD_BUTTON_B: return "SHORT";
                    case GAMEPAD_BUTTON_X: return "SHINE";
                    case GAMEPAD_LEFT_THUMB_UP: return "TYPE/SPIN";
                    case GAMEPAD_RIGHT_THUMB_UP: return "DELIVER";
                    default: return null;
                }
            case 3:
                switch (b) {
                    case GAMEPAD_BUTTON_L1: return "DIVE";
                    case GAMEPAD_BUTTON_R2: return "SPRINT";
                    case GAMEPAD_BUTTON_R1: return "TAP BACK";
                    case GAMEPAD_BUTTON_A: return "STRIKER";
                    case GAMEPAD_BUTTON_B: return "NON-STR.";
                    case GAMEPAD_BUTTON_X: return "THROW N";
                    case GAMEPAD_BUTTON_Y: return "THROW S";
                    case GAMEPAD_LEFT_THUMB_UP: return "MOVE";
                    case GAMEPAD_RIGHT_THUMB_UP: return "CATCH";
                    default: return null;
                }
            default: return null;
        }
    }
}
