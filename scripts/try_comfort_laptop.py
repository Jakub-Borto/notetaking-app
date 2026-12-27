"""The same changes on the laptop. Before: gradlew :app:desktop:drive"""
import sys, os, time; sys.path.insert(0, os.path.dirname(__file__)); from laptop import Laptop
l = Laptop(); time.sleep(2.5); l.tap("Use it offline"); l.tap("New"); l.tap("Note"); l.do("type Comfort"); l.tap("Create note", 1.5)
l.do("held 400 250 640 340 760 200"); l.do("held 400 420 600 480 757 428"); time.sleep(.5)
l.tap("Text box"); l.do("click 480 230"); time.sleep(.6); l.do("type Text over a line"); time.sleep(.6); l.shot("p1"); l.tap("Black pen", 1); l.shot("p2")
l.do("key ctrl VK_S"); print([n for n in l.names() if "Saved" in n]); l.do("wheel 640 500 5"); time.sleep(.6); l.tap("Shapes"); l.tap("Rectangle"); l.do("drag 403 300 600 420"); time.sleep(.6); l.shot("p3")
