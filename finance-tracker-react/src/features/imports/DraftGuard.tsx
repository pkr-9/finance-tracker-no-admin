import { useEffect } from 'react';
import { useBlocker } from 'react-router-dom';
import { Button } from '../../shared/ui/Button';

/** Drafts stay in memory and are never stored in browser persistence. */
export function DraftGuard({dirty}:{dirty:boolean}) {
  const blocker=useBlocker(dirty);
  useEffect(()=>{
    if(!dirty)return;
    const warn=(event:BeforeUnloadEvent)=>{event.preventDefault();};
    window.addEventListener('beforeunload',warn);
    return()=>window.removeEventListener('beforeunload',warn);
  },[dirty]);
  return blocker.state==='blocked'?<section role="alert" className="notice">
    <p>Leave this page and discard your unsaved import changes?</p>
    <Button onClick={()=>blocker.reset()}>Keep editing</Button>
    <Button onClick={()=>blocker.proceed()}>Discard and leave</Button>
  </section>:null;
}
