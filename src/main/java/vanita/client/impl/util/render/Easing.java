package vanita.client.impl.util.render;

/** Easing curves over 0..1: each maps 0 to 0 and 1 to 1. */
public enum Easing {
    Linear {
        @Override
        public double apply(double t) {
            return t;
        }
    },
    SineIn {
        @Override
        public double apply(double t) {
            return 1.0 - Math.cos(t * Math.PI / 2.0);
        }
    },
    SineOut {
        @Override
        public double apply(double t) {
            return Math.sin(t * Math.PI / 2.0);
        }
    },
    SineInOut {
        @Override
        public double apply(double t) {
            return -(Math.cos(Math.PI * t) - 1.0) / 2.0;
        }
    },
    QuadIn {
        @Override
        public double apply(double t) {
            return t * t;
        }
    },
    QuadOut {
        @Override
        public double apply(double t) {
            return 1.0 - (1.0 - t) * (1.0 - t);
        }
    },
    QuadInOut {
        @Override
        public double apply(double t) {
            return inOut(t, 2);
        }
    },
    CubicIn {
        @Override
        public double apply(double t) {
            return Math.pow(t, 3.0);
        }
    },
    CubicOut {
        @Override
        public double apply(double t) {
            return 1.0 - Math.pow(1.0 - t, 3.0);
        }
    },
    CubicInOut {
        @Override
        public double apply(double t) {
            return inOut(t, 3);
        }
    },
    QuartIn {
        @Override
        public double apply(double t) {
            return Math.pow(t, 4.0);
        }
    },
    QuartOut {
        @Override
        public double apply(double t) {
            return 1.0 - Math.pow(1.0 - t, 4.0);
        }
    },
    QuartInOut {
        @Override
        public double apply(double t) {
            return inOut(t, 4);
        }
    },
    QuintIn {
        @Override
        public double apply(double t) {
            return Math.pow(t, 5.0);
        }
    },
    QuintOut {
        @Override
        public double apply(double t) {
            return 1.0 - Math.pow(1.0 - t, 5.0);
        }
    },
    QuintInOut {
        @Override
        public double apply(double t) {
            return inOut(t, 5);
        }
    };

    /** The curve at {@code t}, which should be within 0..1. */
    public abstract double apply(double t);

    /** The power curve sped up in the first half and slowed down in the second. */
    private static double inOut(double t, int power) {
        return t < 0.5 ? Math.pow(2, power - 1) * Math.pow(t, power) : 1.0 - Math.pow(-2.0 * t + 2.0, power) / 2.0;
    }
}
