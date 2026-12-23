import unittest
from unittest.mock import patch
from http.client import HTTPConnection
from threading import Thread
import guide, time, struct

class Tests(unittest.TestCase):
    def test_decisions(self):
        for action in ['open','scroll','stop','delete','tap','shell','',None]:
            for visible in [True,False]:
                expect='open' if visible and action=='open' else 'scroll' if not visible and action=='scroll' else 'stop'
                self.assertEqual(guide.permitted(action,visible),expect)

    def test_size(self):
        self.assertFalse(guide.valid_image(b'bad'))
        self.assertFalse(guide.valid_image(self.png(1920,1080)))
        self.assertTrue(guide.valid_image(self.png(640,200)))
    def png(self,w,h):
        return b'\x89PNG\r\n\x1a\n'+struct.pack('>I4sII',13,b'IHDR',w,h)
    @patch('guide.speak')
    @patch('guide.choose',return_value='open')
    def test_guarded_request(self,choose,speak):
        with guide.http.server.HTTPServer(('127.0.0.1',0),guide.Handler) as s:
            s.secret=b'Bearer test'
            s.goal=None
            s.remaining=6
            s.until=time.monotonic()+30
            def send(key,goal,code):
                thread=Thread(target=s.handle_request)
                thread.start()
                c=HTTPConnection(*s.server_address,timeout=4)
                c.request('POST','/choose',self.png(640,100),{'Authorization':key,'X-Goal':goal,'X-Visible':'yes'})
                r=c.getresponse()
                self.assertEqual(r.status,code)
                r.read()
                c.close()
                thread.join(3)
            send('bad','Apps',403)
            send('Bearer test','Delete',400)
            send('Bearer test','Battery',200)
            send('Bearer test','Battery',409)
            self.assertEqual(choose.call_count,1)

    def test_cli_prompt_precedes_variadic_images(self):
        def fake(command,**options):
            self.assertLess(command.index(next(arg for arg in command if 'classify' in arg)), command.index('--image'))
            self.assertEqual(command[-1],'menu.png')
            (options['cwd']/'answer.json').write_text('{"action":"open"}')
        with patch('guide.subprocess.run',side_effect=fake):
            self.assertEqual(guide.choose(self.png(640,100),'Battery'),'open')
