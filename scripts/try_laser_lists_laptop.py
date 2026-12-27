"""The laser pointer and lists on the laptop. Before: gradlew :app:desktop:drive"""
import sys, os, time; sys.path.insert(0, os.path.dirname(__file__)); from laptop import Laptop
l = Laptop(); time.sleep(2.5); l.tap("Use it offline"); l.tap("New"); l.tap("Note"); l.do("type Lists"); l.tap("Create note", 1.5)
l.do("drag 400 250 700 300"); print("the lasso draws nothing:", "Undo" in l.names()); l.tap("Laser pointer: disappears by itself"); l.do("drag 400 250 700 300"); l.shot("q1"); time.sleep(1.3); l.shot("q2"); time.sleep(3)
l.tap("Text box"); l.do("click 480 300"); time.sleep(.6); l.do("type - first"); l.do("key VK_ENTER"); l.do("key VK_TAB"); l.do("type deeper"); l.do("key VK_ENTER"); l.do("key shift VK_TAB"); l.do("type back"); time.sleep(.4)
l.tap("Lists and levels"); l.tap("Numbers"); l.do("type  after the button"); time.sleep(.5); l.shot("q3"); l.tap("Black pen", 1); l.shot("q4")
