package com.wf.wflib.colony.nest;

/** How a nest is dug. {@code stage} = rooms dug so far; a later stage only ever adds to an earlier one. */
public enum NestShape {

    SPIRAL {
        @Override
        void dig(NestDig dig, int tier, int stage, int stages) {
            double scale = 0.8 + 0.1 * tier;
            dig.mound(0, 0, 8 * scale, 3);
            double depth = 9.0 + 4.6 * stages;
            double turn = 0;
            double y = 3;
            double nextRoom = -5;
            int room = 0;
            double px = 3.4;
            double pz = 0;
            double py = y;
            while (room < stage) {
                double t = Math.max(0, -y / depth);
                double r = 3.4 - 1.4 * t;
                double x = r * Math.cos(turn);
                double z = r * Math.sin(turn);
                dig.tunnel(px, py, pz, x, y, z);
                px = x;
                py = y;
                pz = z;
                if (y <= nextRoom) {
                    double size = 7.2 * scale * (1 - 0.55 * t);
                    double heading = turn + Math.PI * (room % 2 == 0 ? 0.1 : -0.1);
                    int cx = (int) Math.round(Math.cos(heading) * (r + size * 0.8));
                    int cz = (int) Math.round(Math.sin(heading) * (r + size * 0.8));
                    int cy = (int) Math.round(y) - 1;
                    dig.room(cx, cy, cz, size, size * 0.8, 4, 3 + room % 2);
                    dig.tunnel(x, y, z, cx, cy + 2, cz);
                    nextRoom = y - (4.2 + 2.6 * t);
                    room++;
                }
                turn += 0.3;
                y -= 0.3 * r * Math.tan(Math.toRadians(24 + 20 * t));
            }
        }
    },

    BULBS {
        @Override
        void dig(NestDig dig, int tier, int stage, int stages) {
            double scale = 0.85 + 0.08 * tier;
            int mouths = 2 + Math.min(2, tier / 2);
            double phase = dig.random(Math.PI * 2);
            dig.mound(0, 0, 5.5, 3);
            for (int i = 0; i < mouths; i++) {
                double a = phase + i * Math.PI * 2 / mouths;
                double x = Math.cos(a) * 10;
                double z = Math.sin(a) * 10;
                dig.mound(x, z, 5, 3);
                dig.tunnel(x, 3, z, x * 0.9, -3, z * 0.9);
                dig.tunnel(x * 0.9, -3, z * 0.9, 0, -9, 0);
            }
            dig.tunnel(0, 3, 0, 0, -9, 0);
            double y = -9;
            for (int i = 0; i < stage; i++) {
                double a = phase + 0.8 + i * 2.4;
                double size = (3.9 + dig.random(1.0)) * scale;
                double reach = 3.4 + size;
                int cx = (int) Math.round(Math.cos(a) * reach);
                int cz = (int) Math.round(Math.sin(a) * reach);
                int cy = (int) Math.round(y) - 1;
                dig.bulb(cx, cy, cz, size);
                dig.tunnel(0, y, 0, cx, cy, cz);
                if (i + 1 < stage) {
                    dig.tunnel(0, y, 0, 0, y - 4.2, 0);
                    y -= 4.2;
                }
            }
        }
    },

    TOWER {
        @Override
        void dig(NestDig dig, int tier, int stage, int stages) {
            double base = 8.6 + 0.7 * tier;
            int floors = Math.max(1, stage - 1);
            int height = (floors - 1) * TOWER_FLOOR + 9;
            double full = Math.max(1, stages - 2) * TOWER_FLOOR + 9;
            double phase = dig.random(Math.PI * 2);
            dig.tower(base, height, full, phase);
            for (int f = 0; f < floors; f++) {
                dig.floor(base, full, phase, f * TOWER_FLOOR);
            }
            for (int f = 0; f < (stage < stages ? floors : floors - 1); f++) {
                dig.ramp(NestDig.towerRadius(base, full, (f + 1) * TOWER_FLOOR) - 4.2, phase + 2.2 + f * 2.5, f * TOWER_FLOOR, TOWER_FLOOR, f + 1 < floors);
            }
            dig.layRamps();
            dig.tunnel(0, 2.6, -base - 3, 0, 2.6, -base + 5);
            if (stage > 1) {
                dig.room(0, -9, 1, 6, 4.8, 4, 4);
                dig.tunnel(0, 1.5, -base + 4, 5, -3, 0);
                dig.tunnel(5, -3, 0, 2, -7, 2);
            }
        }
    },

    CRYSTAL {
        @Override
        void dig(NestDig dig, int tier, int stage, int stages) {
            dig.foam(stage, stages, 20 + tier * 0.5);
        }
    };

    static final int TOWER_FLOOR = 6;

    abstract void dig(NestDig dig, int tier, int stage, int stages);

    /** Rooms a colony of this tier ends up with. */
    public static int stages(int tier) {
        return 3 + tier;
    }
}
