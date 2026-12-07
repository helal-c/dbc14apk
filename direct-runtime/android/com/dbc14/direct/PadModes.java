package com.dbc14.direct;

/** Context labels only: each control keeps its original XInput code. */
public final class PadModes {
    private PadModes() {}
    public static final int LS=-1,RS=-2,LT=-3,RT=-4;
    public static final int UP=1,DOWN=2,LEFT=4,RIGHT=8,START=0x0010,BACK=0x0020,L3=0x0040,R3=0x0080,LB=0x0100,RB=0x0200,A=0x1000,B=0x2000,X=0x4000,Y=0x8000;
    public enum Mode {
        MENU("MENU","Menu / classic","Use the original controller labels. A/B are commonly confirm/back; controls depend on the current game menu."),
        BAT("BAT","Batting","Left stick: foot placement. Right stick: shot direction/timing. LT aggressive, RT defensive, LB unorthodox, RB advance. X run, Y dive, B return/cancel."),
        PACE("PACE","Pace bowling","Choose Y full, A good, B short. Left stick selects delivery angle/type and swing/seam. During the run-up move right stick down to start arm rotation, then up to release. LB/RB slow/fast. LT over/around, RT new ball when offered."),
        SPIN("SPIN","Spin bowling","Choose delivery type with left stick, then Y full, A good or B short. Rotate left stick to generate spin; flick right stick up at release. LT over/around, RT new ball when offered."),
        FIELD("FIELD","Fielding","Left stick moves, right stick catches, RT sprints. LB slide/dive, RB tap back. Y/X target striker/non-striker stumps; A/B throw to striker/non-striker fielder. D-pad up appeals when appropriate.");
        public final String shortName,title,help;
        Mode(String shortName,String title,String help){this.shortName=shortName;this.title=title;this.help=help;}
    }
    public static String original(int code){
        switch(code){
            case LS:return "LS";case RS:return "RS";case LT:return "LT";case RT:return "RT";
            case LB:return "LB";case RB:return "RB";case L3:return "L3";case R3:return "R3";
            case UP:return "UP";case DOWN:return "DOWN";case LEFT:return "LEFT";case RIGHT:return "RIGHT";
            case START:return "START";case BACK:return "BACK";
            case A:return "A";case B:return "B";case X:return "X";case Y:return "Y";default:return "";
        }
    }
    public static String label(Mode mode,int code){
        if(mode==null)mode=Mode.MENU;
        switch(mode){
            case BAT:
                switch(code){
                    case LS:return "FOOTWORK";case RS:return "SHOT";
                    case LT:return "AGGRESSIVE";case RT:return "DEFEND";case LB:return "UNORTH.";case RB:return "ADVANCE";
                    case X:return "RUN";case Y:return "DIVE";case B:return "RETURN";
                    default:return original(code);
                }
            case PACE:
            case SPIN:
                switch(code){
                    case LS:return mode==Mode.PACE?"ANGLE / SWING":"TYPE / SPIN";
                    case RS:return mode==Mode.PACE?"JUMP / RELEASE":"RELEASE";
                    case LT:return "OVER/AROUND";case RT:return "NEW BALL";
                    case LB:return mode==Mode.PACE?"SLOWER":"LB";
                    case RB:return mode==Mode.PACE?"FASTER":"RB";
                    case X:return "SHINE";case Y:return "FULL";case A:return "GOOD";case B:return "SHORT";
                    case UP:return "FIELD";case LEFT:return "POWERPLAY";case DOWN:return "PRESET";case RIGHT:return "BOWLER";
                    default:return original(code);
                }
            case FIELD:
                switch(code){
                    case LS:return "MOVE";case RS:return "CATCH";case RT:return "SPRINT";
                    case LB:return "DIVE";case RB:return "TAP BACK";
                    case Y:return "STUMPS S";case X:return "STUMPS N";case A:return "THROW S";case B:return "THROW N";
                    case UP:return "APPEAL";
                    default:return original(code);
                }
            default:return original(code);
        }
    }
}
